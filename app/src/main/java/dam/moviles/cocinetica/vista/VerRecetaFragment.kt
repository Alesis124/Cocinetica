package dam.moviles.cocinetica.vista

import ComentariosAdapter
import IngredienteAdapter
import android.app.AlertDialog
import android.graphics.Bitmap
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.navigation.NavOptions
import com.google.android.material.chip.Chip
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.LinearLayoutManager
import dam.moviles.cocinetica.R
import dam.moviles.cocinetica.databinding.FragmentVerRecetaBinding
import dam.moviles.cocinetica.modelo.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class VerRecetaFragment : Fragment() {

    private lateinit var binding: FragmentVerRecetaBinding
    private val args: VerRecetaFragmentArgs by navArgs()
    private val repository = CocineticaRepository()

    private var idUsuarioActual: Int = -1
    private var recetaGuardada: Boolean = false
    private var idReceta: Int = -1

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentVerRecetaBinding.inflate(inflater, container, false)
        idReceta = args.idReceta

        habilitarInteraccion(false)
        cargarDatos()
        configurarBotones()
        return binding.root
    }

    private fun mostrarEtiquetas(receta: Receta) {
        val grupo = binding.chipGroupEtiquetasReceta
        grupo.removeAllViews()
        val etiquetas = receta.etiquetasSet()
        for (etiqueta in etiquetas) {
            val chip = layoutInflater.inflate(R.layout.chip_etiqueta_info, grupo, false) as Chip
            chip.setText(etiqueta.titulo)
            grupo.addView(chip)
        }
        grupo.visibility = if (etiquetas.isEmpty()) View.GONE else View.VISIBLE
    }

    /** El botón de editar solo aparece si la receta es tuya. */
    private fun configurarEditar(receta: Receta) {
        val esMia = receta.id_usuario == idUsuarioActual
        binding.btnEditar.visibility = if (esMia) View.VISIBLE else View.GONE
        if (!esMia) return
        binding.btnEditar.setOnClickListener {
            val opciones = NavOptions.Builder()
                .setEnterAnim(R.anim.fade_in)
                .setExitAnim(R.anim.fade_out)
                .setPopEnterAnim(R.anim.fade_in)
                .setPopExitAnim(R.anim.fade_out)
                .build()
            findNavController().navigate(R.id.creaRecetaFragment, bundleOf("idReceta" to idReceta), opciones)
        }
    }

    private fun mostrarCargando(mostrar: Boolean) {
        val capa = binding.layoutCargando
        if (mostrar) {
            capa.animate().cancel()
            capa.alpha = 1f
            capa.visibility = View.VISIBLE
            binding.progresoCarga.visibility = View.VISIBLE
            binding.txtCargando.setText(R.string.cargando_receta)
        } else {
            capa.animate().alpha(0f).setDuration(280).withEndAction { capa.visibility = View.GONE }.start()
        }
    }

    private fun mostrarErrorCarga() {
        binding.progresoCarga.visibility = View.GONE
        binding.txtCargando.setText(R.string.error_cargar_receta)
    }

    private class DatosReceta(
        val receta: Receta,
        val valoraciones: List<Valoracion>,
        val guardadas: List<Receta>,
        val contiene: List<Contiene>,
        val ingredientes: List<Ingrediente>,
        val unidades: List<UM>,
        val pasos: List<Paso>
    )

    private fun cargarDatos(conOverlay: Boolean = true) {
        if (conOverlay) mostrarCargando(true)
        lifecycleScope.launch {
            try {
                val email = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email ?: return@launch
                val usuario = repository.consultaUsuarioPorCorreo(email)
                idUsuarioActual = usuario.id_usuario

                // Los comentarios se cargan en paralelo con el resto de la receta
                cargarComentarios()

                // Antes: ~10 peticiones una detrás de otra (el tiempo era la SUMA).
                // Ahora salen todas a la vez (el tiempo es el de la más lenta).
                val datos = coroutineScope {
                    val receta = async { repository.consultaRecetaPorId(idReceta) }
                    val valoraciones = async { repository.leerValoraciones() }
                    val guardadas = async { repository.obtenerRecetasGuardadas(idUsuarioActual) }
                    val contiene = async { repository.obtenerContienePorReceta(idReceta) }
                    val ingredientes = async { repository.obtenerIngredientes() }
                    val unidades = async { repository.obtenerUM() }
                    val pasos = async { repository.obtenerPasosPorReceta(idReceta) }
                    DatosReceta(
                        receta.await(), valoraciones.await(), guardadas.await(),
                        contiene.await(), ingredientes.await(), unidades.await(), pasos.await()
                    )
                }

                val receta = datos.receta
                mostrarEtiquetas(receta)
                configurarEditar(receta)
                binding.txtNombreReceta.text = receta.nombre
                binding.descripcionReceta.text = "Hecho por ${receta.usuario}"
                binding.descripcionReceta.setOnClickListener { abrirPerfilUsuario(receta.id_usuario) }
                binding.tiempotxt.text = "${receta.duracion} minutos"
                binding.ratingBar.rating = receta.valoracion.toFloat()

                // La imagen (base64) se decodifica fuera del hilo principal
                val bitmap = if (!receta.imagen.isNullOrEmpty()) {
                    withContext(Dispatchers.Default) { base64ToBitmap(receta.imagen) }
                } else null
                if (bitmap != null) {
                    binding.imagenReceta.setImageBitmap(bitmap)
                } else {
                    binding.imagenReceta.setImageResource(R.drawable.sinimagenplato)
                }

                val valoracionUsuario = datos.valoraciones
                    .firstOrNull { it.id_usuario == idUsuarioActual && it.id_receta == idReceta }
                binding.ratingBarUsuario.rating = valoracionUsuario?.valoracion?.toFloat() ?: 0f

                recetaGuardada = datos.guardadas.any { it.id_receta == idReceta }
                actualizarTextoBoton()

                val ingredienteList = datos.ingredientes.filter { ingrediente ->
                    datos.contiene.any { contiene -> contiene.id_ingrediente == ingrediente.id_ingrediente }
                }
                binding.reciclerIngrdientes.layoutManager = LinearLayoutManager(requireContext())
                binding.reciclerIngrdientes.adapter = IngredienteAdapter(datos.contiene, ingredienteList, datos.unidades)

                binding.reciclerPasos.layoutManager = LinearLayoutManager(requireContext())
                binding.reciclerPasos.adapter = PasoAdapter(datos.pasos)

                habilitarInteraccion(true)
                if (conOverlay) mostrarCargando(false)

            } catch (e: Exception) {
                mostrarErrorCarga()
                Toast.makeText(requireContext(), "Error al cargar la receta: ${e.message}", Toast.LENGTH_LONG).show()
                e.printStackTrace()
            }
        }
    }

    private fun base64ToBitmap(base64String: String): Bitmap? {
        return try {
            val decodedBytes = android.util.Base64.decode(base64String, android.util.Base64.DEFAULT)
            android.graphics.BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
    }

    private fun cargarComentarios() {
        lifecycleScope.launch {
            try {
                val (comentariosList, valoracionesMap, usuariosList) = coroutineScope {
                    val c = async { repository.obtenerComentariosPorReceta(idReceta) }
                    val v = async { repository.obtenerValoracionesComentarios(idReceta) }
                    val u = async { repository.obtenerUsuarios() }
                    Triple(c.await(), v.await(), u.await())
                }
                val usuariosMap = usuariosList.associateBy({ it.id_usuario }, { it.usuario })

                binding.txtSinComentarios.visibility = if (comentariosList.isEmpty()) View.VISIBLE else View.GONE

                binding.recyclerComentarios.layoutManager = LinearLayoutManager(requireContext())
                binding.recyclerComentarios.adapter = ComentariosAdapter(
                    comentariosList,
                    valoracionesMap,
                    usuariosMap,
                    idUsuarioActual,
                    onEliminarClick = { comentario ->
                        mostrarDialogoConfirmacionEliminar(comentario)
                    },
                    onUsuarioClick = { idAutorComentario -> abrirPerfilUsuario(idAutorComentario) },
                    onIrClick = { idRecetaComentario ->
                        // Navegar a la receta del comentario si es diferente a la actual
                        if (idRecetaComentario != idReceta) {
                            val action = VerRecetaFragmentDirections.actionVerRecetaFragmentSelf(
                                idRecetaComentario,
                                origen = args.origen
                            )
                            findNavController().navigate(action)
                        }
                    }
                )
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(context, "Error al cargar comentarios: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }


    private fun mostrarDialogoConfirmacionEliminar(comentario: Comentario) {
        AlertDialog.Builder(requireContext())
            .setTitle("Eliminar comentario")
            .setMessage("¿Estás seguro de que deseas eliminar este comentario?")
            .setPositiveButton("Sí") { _, _ -> eliminarComentario(comentario.id_comentario) }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun eliminarComentario(idComentario: Int) {
        lifecycleScope.launch {
            try {
                val response = repository.eliminarComentario(idComentario)
                if (response.isSuccessful && response.body()?.error == null) {
                    Toast.makeText(requireContext(), "Comentario eliminado", Toast.LENGTH_SHORT).show()
                    cargarDatos(false)
                } else {
                    Toast.makeText(requireContext(), "Error al eliminar", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun configurarBotones() {
        binding.btnVolver.setOnClickListener {
            when (args.origen) {
                "completado" -> {
                    // Ir a inicioFragment
                    findNavController().navigate(R.id.action_verRecetaFragment_to_inicioFragment)
                }
                "cuenta" -> {
                    // Ir directamente a cuentaFragment con recarga forzada
                    val action = VerRecetaFragmentDirections.actionVerRecetaFragmentToCuentaFragment("comentarios")
                    findNavController().navigate(action)
                }
                else -> {
                    // Comportamiento por defecto: ir atrás
                    requireActivity().onBackPressed()
                }
                }
        }

        binding.btnGuardar.setOnClickListener {
            lifecycleScope.launch {
                val exito = if (recetaGuardada) {
                    repository.eliminarRecetaGuardada(idUsuarioActual, idReceta)
                } else {
                    repository.agregarRecetaGuardada(idUsuarioActual, idReceta)
                }

                if (exito) {
                    recetaGuardada = !recetaGuardada
                    actualizarTextoBoton()
                } else {
                    Toast.makeText(requireContext(), "Error al guardar", Toast.LENGTH_SHORT).show()
                }
            }
        }

        binding.btnEnviarComentario.setOnClickListener {
            val texto = binding.editTextComentario.text.toString().trim()
            val nota = binding.ratingBarUsuario.rating.toInt()

            if (texto.isEmpty()) {
                Toast.makeText(requireContext(), "Escribe un comentario", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val comentarioRequest = ComentarioRequest(
                texto = texto,
                id_usuario = idUsuarioActual,
                id_receta = idReceta
            )

            lifecycleScope.launch {
                try {
                    val response = repository.insertarComentario(comentarioRequest)

                    if (response.isSuccessful) {
                        if (nota > 0) {
                            val exito = repository.insertarOActualizarValoracionExistente(
                                idUsuario = idUsuarioActual,
                                idReceta = idReceta,
                                valoracionInt = nota
                            )
                            if (exito) {
                                // La nota quedaba guardada pero la media de la receta nunca se recalculaba
                                val mediaOk = repository.actualizarMediaValoracionDeReceta(idReceta)
                                if (mediaOk) {
                                    Toast.makeText(context, "Comentario y valoración enviados", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "Comentario enviado, pero no se pudo actualizar la media", Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "Comentario enviado, error al valorar", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            Toast.makeText(context, "Comentario enviado", Toast.LENGTH_SHORT).show()
                        }

                        binding.editTextComentario.setText("")
                        binding.ratingBarUsuario.rating = 0f
                        cargarDatos(false)
                    } else {
                        Toast.makeText(context, "Error al comentar", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }

        binding.btnValorar.setOnClickListener {
            val nota = binding.ratingBarUsuario.rating.toInt()

            if (nota == 0) {
                Toast.makeText(context, "Selecciona una valoración", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            lifecycleScope.launch {
                try {
                    // 1. Guardar la valoración del usuario
                    val exitoGuardar = repository.insertarOActualizarValoracionExistente(
                        idUsuario = idUsuarioActual,
                        idReceta = idReceta,
                        valoracionInt = nota
                    )

                    if (exitoGuardar) {
                        // 2. Actualizar la media
                        val exitoActualizar = repository.actualizarMediaValoracionDeReceta(idReceta)

                        if (exitoActualizar) {
                            // Actualizar UI
                            val recetaActualizada = repository.consultaRecetaPorId(idReceta)
                            binding.ratingBar.rating = recetaActualizada.valoracion.toFloat()

                            // Refrescar los comentarios para mostrar la valoración actualizada
                            cargarComentarios()

                            Toast.makeText(context, "Valoración actualizada", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Error al actualizar media", Toast.LENGTH_SHORT).show()
                        }
                    } else {
                        Toast.makeText(context, "Error al guardar valoración", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(context, "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    e.printStackTrace()
                }
            }
        }
    }

    private fun actualizarTextoBoton() {
        binding.btnGuardar.text = if (recetaGuardada) "Quitar de guardados" else "Guardar"
        binding.btnGuardar.setIconResource(
            if (recetaGuardada) R.drawable.ic_bookmark_filled else R.drawable.ic_bookmark_outline
        )
    }

    private fun habilitarInteraccion(habilitar: Boolean) {
        binding.btnGuardar.isEnabled = habilitar
        binding.btnValorar.isEnabled = habilitar
        binding.ratingBarUsuario.isEnabled = habilitar
        binding.editTextComentario.isEnabled = habilitar
        binding.btnEnviarComentario.isEnabled = habilitar
    }
}
