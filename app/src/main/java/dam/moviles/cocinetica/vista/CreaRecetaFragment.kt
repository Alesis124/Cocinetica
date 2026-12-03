package dam.moviles.cocinetica.vista

import android.Manifest
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import dam.moviles.cocinetica.databinding.FragmentCreaRecetaBinding
import dam.moviles.cocinetica.R
import dam.moviles.cocinetica.modelo.Contiene
import dam.moviles.cocinetica.modelo.Etiqueta
import dam.moviles.cocinetica.modelo.IngredienteUI
import dam.moviles.cocinetica.modelo.PasoUI
import com.bumptech.glide.Glide
import com.google.android.material.chip.Chip
import dam.moviles.cocinetica.modelo.Receta
import dam.moviles.cocinetica.viewModel.CreaRecetaViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

class CreaRecetaFragment : Fragment() {

    private lateinit var binding: FragmentCreaRecetaBinding
    private lateinit var viewModel: CreaRecetaViewModel
    private val unidades = listOf("g", "kg", "ml", "l", "cucharada", "taza", "pieza")
    private val args: CreaRecetaFragmentArgs by navArgs()
    private val modoEdicion get() = args.idReceta != -1

    private fun listaUnidades(): List<String> =
        (unidades + viewModel.unidadesDisponibles.map { it.medida }).distinct()

    // Registros para los resultados de actividad
    private val cameraLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) {
            viewModel.imagenUri.value?.let { uri ->
                cargarImagenDesdeUri(uri)
            }
        } else {
            Toast.makeText(requireContext(), "Error al tomar la foto", Toast.LENGTH_SHORT).show()
        }
    }

    private val galleryLauncher = registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let {
            viewModel.setImagenUri(it)
            cargarImagenDesdeUri(it)
        }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        binding = FragmentCreaRecetaBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        viewModel = ViewModelProvider(this)[CreaRecetaViewModel::class.java]

        // Configurar el click listener para el botón de imagen
        binding.imageButton.setOnClickListener {
            mostrarDialogoSeleccionImagen()
        }

        // Observar cambios en la imagen
        viewModel.imagenBase64.observe(viewLifecycleOwner) { base64 ->
            base64?.let {
                val decodedBytes = Base64.decode(it, Base64.DEFAULT)
                val bitmap = BitmapFactory.decodeByteArray(decodedBytes, 0, decodedBytes.size)
                binding.imageButton.setImageBitmap(bitmap)
            }
        }

        viewModel.cargarDatosDisponibles()
        viewModel.cargarUsuarioDesdeFirebase()

        viewModel.usuario.observe(viewLifecycleOwner) { usuario ->
            binding.buttonGuardar.isEnabled = (usuario != null) && (!modoEdicion || viewModel.edicionCargada)
            if (usuario == null) {
                Toast.makeText(requireContext(), "No hay usuario logueado", Toast.LENGTH_SHORT).show()
            }
        }

        binding.buttonAgregarIngrediente.setOnClickListener {
            sincronizarDatosConViewModel()
            viewModel.agregarIngrediente()
            renderIngredientes()
        }

        binding.buttonAgregarPaso.setOnClickListener {
            sincronizarDatosConViewModel()
            viewModel.agregarPaso()
            renderPasos()
        }

        configurarEtiquetas()
        if (modoEdicion) {
            binding.tituloCrearReceta.setText(R.string.editar_receta)
            binding.buttonGuardar.setText(R.string.guardar_cambios)
            cargarRecetaParaEditar()
        }

        renderIngredientes()
        renderPasos()
        inicializarBotones()
    }

    // ------------------------------------------------------------------ etiquetas
    private fun configurarEtiquetas() {
        val grupo = binding.chipGroupEtiquetas
        grupo.removeAllViews()
        for (etiqueta in Etiqueta.values()) {
            val chip = layoutInflater.inflate(R.layout.chip_etiqueta, grupo, false) as Chip
            chip.setText(etiqueta.titulo)
            chip.isChecked = viewModel.etiquetas.contains(etiqueta)
            chip.setOnCheckedChangeListener { _, marcada ->
                if (marcada) viewModel.etiquetas.add(etiqueta) else viewModel.etiquetas.remove(etiqueta)
            }
            grupo.addView(chip)
        }
    }

    // ------------------------------------------------------------------ modo edición
    private class DatosEdicion(
        val receta: Receta,
        val contiene: List<Contiene>,
        val ingredientes: List<dam.moviles.cocinetica.modelo.Ingrediente>,
        val unidades: List<dam.moviles.cocinetica.modelo.UM>,
        val pasos: List<dam.moviles.cocinetica.modelo.Paso>
    )

    private fun formatoCantidad(valor: Double): String =
        if (valor % 1.0 == 0.0) valor.toLong().toString() else valor.toString()

    private fun cargarRecetaParaEditar() {
        if (viewModel.edicionCargada) {
            // Rotación de pantalla: los datos ya están en el ViewModel
            mostrarImagenOriginal()
            return
        }
        binding.buttonGuardar.isEnabled = false
        lifecycleScope.launch {
            try {
                val repo = viewModel.repository
                val datos = coroutineScope {
                    val r = async { repo.consultaRecetaPorId(args.idReceta) }
                    val c = async { repo.obtenerContienePorReceta(args.idReceta) }
                    val i = async { repo.obtenerIngredientes() }
                    val u = async { repo.obtenerUM() }
                    val p = async { repo.obtenerPasosPorReceta(args.idReceta) }
                    DatosEdicion(r.await(), c.await(), i.await(), u.await(), p.await())
                }

                viewModel.ingredientesDisponibles = datos.ingredientes
                viewModel.unidadesDisponibles = datos.unidades
                viewModel.nombreEdicion = datos.receta.nombre
                viewModel.duracionEdicion = datos.receta.duracion
                viewModel.imagenOriginal = datos.receta.imagen
                viewModel.contieneOriginal = datos.contiene
                viewModel.pasosOriginales = datos.pasos

                viewModel.ingredientes.clear()
                viewModel.ingredientes.addAll(datos.contiene.map { c ->
                    IngredienteUI(
                        cantidad = formatoCantidad(c.cantidad),
                        unidad = datos.unidades.firstOrNull { it.id_um == c.id_um }?.medida ?: "",
                        nombre = datos.ingredientes.firstOrNull { it.id_ingrediente == c.id_ingrediente }?.nombre ?: ""
                    )
                })
                viewModel.pasos.clear()
                viewModel.pasos.addAll(datos.pasos.map { PasoUI(descripcion = it.texto, idPaso = it.id_paso) })
                viewModel.etiquetas.clear()
                viewModel.etiquetas.addAll(Etiqueta.desdeCsv(datos.receta.etiquetas))
                viewModel.edicionCargada = true

                binding.editTextNombre.setText(viewModel.nombreEdicion)
                binding.editTextDuracion.setText(viewModel.duracionEdicion.toString())
                configurarEtiquetas()
                renderIngredientes()
                renderPasos()
                mostrarImagenOriginal()
                binding.buttonGuardar.isEnabled = viewModel.usuario.value != null
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "No se pudo cargar la receta: ${e.message}", Toast.LENGTH_LONG).show()
                e.printStackTrace()
            }
        }
    }

    private fun mostrarImagenOriginal() {
        val original = viewModel.imagenOriginal
        if (original.isNullOrEmpty() || viewModel.imagenBase64.value != null) return
        val bytes = try { Base64.decode(original, Base64.DEFAULT) } catch (e: Exception) { null } ?: return
        Glide.with(this).load(bytes).centerCrop().into(binding.imageButton)
    }

    private fun guardarCambios() {
        if (!viewModel.edicionCargada) return
        val nombre = binding.editTextNombre.text.toString().trim()
        val duracion = binding.editTextDuracion.text.toString().toIntOrNull() ?: 0

        lifecycleScope.launch {
            try {
                val ingredientes = viewModel.ingredientes.map { ing ->
                    val idIng = viewModel.repository.obtenerOInsertarIngrediente(ing.nombre)
                    val idUM = viewModel.obtenerIdUMPorNombre(ing.unidad)
                    val cantidad = ing.cantidad.replace(',', '.').toDoubleOrNull()
                    if (idUM == null || cantidad == null) {
                        throw IllegalArgumentException("Unidad o cantidad inválida para ingrediente '${ing.nombre}'")
                    }
                    Contiene(args.idReceta, idIng, idUM, cantidad)
                }
                val pasos = viewModel.pasos.filter { it.descripcion.isNotBlank() }

                if (nombre.isBlank() || duracion <= 0 || ingredientes.isEmpty() || pasos.isEmpty()) {
                    Toast.makeText(requireContext(), "Completa todos los campos correctamente", Toast.LENGTH_SHORT).show()
                    return@launch
                }

                binding.buttonGuardar.isEnabled = false
                val ok = viewModel.repository.actualizarRecetaCompleta(
                    idReceta = args.idReceta,
                    nombre = nombre,
                    duracion = duracion,
                    imagenBase64 = viewModel.imagenBase64.value,   // null = se conserva la actual
                    etiquetas = Etiqueta.aCsv(viewModel.etiquetas),
                    ingredientesAntes = viewModel.contieneOriginal,
                    ingredientesNuevos = ingredientes,
                    pasosAntes = viewModel.pasosOriginales,
                    pasosNuevos = pasos.map { it.idPaso to it.descripcion.trim() }
                )

                if (ok) {
                    // Se vuelve a leer la receta para comprobar que el servidor guardó las etiquetas
                    val guardada = try { viewModel.repository.consultaRecetaPorId(args.idReceta) } catch (e: Exception) { null }
                    val sinGuardar = guardada != null &&
                        Etiqueta.desdeCsv(guardada.etiquetas) != viewModel.etiquetas.toSet()
                    if (sinGuardar) {
                        Toast.makeText(requireContext(), R.string.etiquetas_no_guardadas, Toast.LENGTH_LONG).show()
                    } else {
                        Toast.makeText(requireContext(), R.string.cambios_guardados, Toast.LENGTH_SHORT).show()
                    }
                    findNavController().popBackStack()
                } else {
                    binding.buttonGuardar.isEnabled = true
                    Toast.makeText(requireContext(), R.string.error_guardar_cambios, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                binding.buttonGuardar.isEnabled = true
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
                e.printStackTrace()
            }
        }
    }

    private fun mostrarDialogoSeleccionImagen() {
        val opciones = arrayOf("Tomar foto", "Elegir de galería", "Cancelar")
        AlertDialog.Builder(requireContext())
            .setTitle("Seleccionar imagen de receta")
            .setItems(opciones) { _, which ->
                when (which) {
                    0 -> checkCameraPermissionAndOpenCamera()
                    1 -> abrirGaleria()
                    2 -> {} // Cancelar
                }
            }
            .show()
    }

    private fun checkCameraPermissionAndOpenCamera() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            arrayOf(Manifest.permission.CAMERA)
        } else {
            arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }

        if (permissions.all { ContextCompat.checkSelfPermission(requireContext(), it) == PackageManager.PERMISSION_GRANTED }) {
            abrirCamara()
        } else {
            requestPermissions(permissions, 1001)
        }
    }

    private fun abrirCamara() {
        try {
            val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
            val imageFileName = "JPEG_${timeStamp}_"
            val storageDir = requireContext().getExternalFilesDir(Environment.DIRECTORY_PICTURES)
            val imageFile = File.createTempFile(imageFileName, ".jpg", storageDir)

            val photoPath = imageFile.absolutePath
            viewModel.setCurrentPhotoPath(photoPath)

            val uri = FileProvider.getUriForFile(
                requireContext(),
                "${requireContext().packageName}.provider",
                imageFile
            )

            viewModel.setImagenUri(uri)
            cameraLauncher.launch(uri)
        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Error al abrir cámara: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun abrirGaleria() {
        galleryLauncher.launch("image/*")
    }

    private fun cargarImagenDesdeUri(uri: Uri) {
        try {
            val inputStream = requireContext().contentResolver.openInputStream(uri)
            val bitmap = BitmapFactory.decodeStream(inputStream)
            inputStream?.close()

            // Redimensionar para optimización
            val maxLado = 1024f
            val escala = minOf(1f, maxLado / maxOf(bitmap.width, bitmap.height))
            val resizedBitmap = if (escala < 1f) {
                Bitmap.createScaledBitmap(bitmap, (bitmap.width * escala).toInt(), (bitmap.height * escala).toInt(), true)
            } else bitmap

            // Mostrar la imagen
            binding.imageButton.setImageBitmap(resizedBitmap)

            // Convertir a Base64 y guardar en ViewModel
            viewModel.setImagenBase64(viewModel.bitmapToBase64(resizedBitmap))

        } catch (e: Exception) {
            Toast.makeText(requireContext(), "Error al cargar imagen", Toast.LENGTH_SHORT).show()
            e.printStackTrace()
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 1001 && grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            abrirCamara()
        } else {
            Toast.makeText(requireContext(), "Permisos necesarios denegados", Toast.LENGTH_SHORT).show()
        }
    }

    private fun inicializarBotones() {
        binding.buttonVolver.setOnClickListener {
            if (modoEdicion) {
                findNavController().popBackStack()
            } else if(args.tab == "nada" && !args.cuenta) {
                requireActivity().onBackPressed()
            } else {
                val action = CreaRecetaFragmentDirections.actionCreaRecetaFragmentToCuentaFragment(args.tab)
                findNavController().navigate(action)
            }
        }

        binding.buttonGuardar.setOnClickListener {
            sincronizarDatosConViewModel()

            if (modoEdicion) {
                guardarCambios()
                return@setOnClickListener
            }

            lifecycleScope.launch {
                val nombre = binding.editTextNombre.text.toString().trim()
                val duracionStr = binding.editTextDuracion.text.toString()
                val duracion = duracionStr.toIntOrNull() ?: 0
                val idUsuario = viewModel.usuario.value?.id_usuario ?: return@launch

                val receta = Receta(
                    id_receta = 0,
                    nombre = nombre,
                    duracion = duracion,
                    valoracion = "0",
                    imagen = viewModel.imagenBase64.value ?: "",
                    id_usuario = idUsuario,
                    etiquetas = Etiqueta.aCsv(viewModel.etiquetas)
                )

                try {
                    val ingredientesList = viewModel.ingredientes.map { ing ->
                        val idIng = viewModel.repository.obtenerOInsertarIngrediente(ing.nombre)
                        val idUM = viewModel.obtenerIdUMPorNombre(ing.unidad)
                        val cantidad = ing.cantidad.replace(',', '.').toDoubleOrNull()

                        if (idUM == null || cantidad == null) {
                            throw IllegalArgumentException("Unidad o cantidad inválida para ingrediente '${ing.nombre}'")
                        }

                        Contiene(0, idIng, idUM, cantidad)
                    }

                    val pasosList = viewModel.pasos.mapNotNull { it.descripcion.takeIf { it.isNotBlank() } }

                    if (nombre.isBlank() || ingredientesList.isEmpty() || pasosList.isEmpty()) {
                        Toast.makeText(requireContext(), "Completa todos los campos correctamente", Toast.LENGTH_SHORT).show()
                        return@launch
                    }

                    val idReceta = viewModel.repository.insertarRecetaCompleta(receta, ingredientesList, pasosList)
                    val recetaInsertada = viewModel.repository.consultaRecetaPorId(idReceta ?: 0)

                    if (recetaInsertada != null) {
                        Toast.makeText(requireContext(), "Receta guardada con éxito", Toast.LENGTH_SHORT).show()
                        val action = CreaRecetaFragmentDirections.actionCreaRecetaFragmentToCompletadoFragment(recetaInsertada.id_receta)
                        findNavController().navigate(action)
                    } else {
                        Toast.makeText(requireContext(), "Error al confirmar receta guardada", Toast.LENGTH_SHORT).show()
                        findNavController().navigate(R.id.action_creaRecetaFragment_to_errorFragment)
                    }

                } catch (e: Exception) {
                    Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_LONG).show()
                    e.printStackTrace()
                }
            }
        }
    }

    private fun sincronizarDatosConViewModel() {
        // Sincronizar ingredientes
        for (i in 0 until binding.layoutIngredientes.childCount) {
            val ingredienteView = binding.layoutIngredientes.getChildAt(i)
            val etCantidad = ingredienteView.findViewById<EditText>(R.id.editTextCantidad)
            val etNombre = ingredienteView.findViewById<EditText>(R.id.editTextNombreIngrediente)
            val menuUnidad = ingredienteView.findViewById<AutoCompleteTextView>(R.id.spinnerUnidad)

            if (i < viewModel.ingredientes.size) {
                viewModel.ingredientes[i].cantidad = etCantidad.text.toString()
                viewModel.ingredientes[i].nombre = etNombre.text.toString()
                val unidadElegida = menuUnidad.text.toString()
                if (unidadElegida.isNotBlank()) viewModel.ingredientes[i].unidad = unidadElegida
            }
        }

        // Sincronizar pasos
        for (i in 0 until binding.layoutPasos.childCount) {
            val pasoView = binding.layoutPasos.getChildAt(i)
            val etDescripcion = pasoView.findViewById<EditText>(R.id.etDescripcionPaso)

            if (i < viewModel.pasos.size) {
                viewModel.pasos[i].descripcion = etDescripcion.text.toString()
            }
        }
    }

    /** Cuánto suben o bajan los botones − / + según la unidad (50 g, 0,5 kg, 1 cucharada...). */
    private fun pasoCantidad(unidad: String): Double = when (unidad) {
        "g", "ml" -> 50.0
        "kg", "l", "taza" -> 0.5
        else -> 1.0
    }

    private fun cambiarCantidad(index: Int, campo: EditText, signo: Int) {
        val actual = campo.text.toString().replace(',', '.').toDoubleOrNull() ?: 0.0
        val nueva = (actual + signo * pasoCantidad(viewModel.ingredientes[index].unidad)).coerceAtLeast(0.0)
        val texto = formatoCantidad(nueva)
        campo.setText(texto)
        viewModel.ingredientes[index].cantidad = texto
    }

    private fun renderIngredientes() {
        binding.layoutIngredientes.removeAllViews()
        val opciones = listaUnidades()
        val nombresConocidos = viewModel.ingredientesDisponibles.map { it.nombre }

        viewModel.ingredientes.forEachIndexed { index, ingrediente ->
            val ingredienteView = layoutInflater.inflate(R.layout.item_ingrediente, binding.layoutIngredientes, false)

            val tvNumero = ingredienteView.findViewById<TextView>(R.id.textViewOrdenIngrediente)
            val etCantidad = ingredienteView.findViewById<EditText>(R.id.editTextCantidad)
            val etNombre = ingredienteView.findViewById<AutoCompleteTextView>(R.id.editTextNombreIngrediente)
            val menuUnidad = ingredienteView.findViewById<AutoCompleteTextView>(R.id.spinnerUnidad)
            val btnEliminar = ingredienteView.findViewById<ImageButton>(R.id.buttonEliminarIngrediente)
            val btnMas = ingredienteView.findViewById<View>(R.id.btnMasCantidad)
            val btnMenos = ingredienteView.findViewById<View>(R.id.btnMenosCantidad)

            tvNumero.text = "${index + 1}"
            etCantidad.setText(ingrediente.cantidad)
            etNombre.setText(ingrediente.nombre)
            // Sugerencias de ingredientes que ya existen (evita duplicados como "Tomate" y "tomate")
            etNombre.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, nombresConocidos))

            etCantidad.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    viewModel.ingredientes[index].cantidad = etCantidad.text.toString()
                }
            }

            etNombre.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    viewModel.ingredientes[index].nombre = etNombre.text.toString()
                }
            }
            etNombre.setOnItemClickListener { _, _, _, _ ->
                viewModel.ingredientes[index].nombre = etNombre.text.toString()
            }

            // Unidad: desplegable moderno. Si no había ninguna, se parte de la primera de la lista.
            val unidadActual = if (ingrediente.unidad in opciones) ingrediente.unidad else opciones.first()
            viewModel.ingredientes[index].unidad = unidadActual
            menuUnidad.setAdapter(ArrayAdapter(requireContext(), android.R.layout.simple_dropdown_item_1line, opciones))
            menuUnidad.setText(unidadActual, false)
            menuUnidad.setOnItemClickListener { _, _, pos, _ ->
                viewModel.ingredientes[index].unidad = opciones[pos]
            }

            btnMas.setOnClickListener { cambiarCantidad(index, etCantidad, 1) }
            btnMenos.setOnClickListener { cambiarCantidad(index, etCantidad, -1) }

            btnEliminar.setOnClickListener {
                ocultarTecladoYQuitarFoco()
                sincronizarDatosConViewModel()
                viewModel.eliminarIngrediente(index)
                renderIngredientes()
            }

            binding.layoutIngredientes.addView(ingredienteView)
        }
    }

    private fun renderPasos() {
        binding.layoutPasos.removeAllViews()
        viewModel.pasos.forEachIndexed { index, paso ->
            val pasoView = layoutInflater.inflate(R.layout.item_paso, binding.layoutPasos, false)

            val tvNumeroPaso = pasoView.findViewById<TextView>(R.id.tvNumeroPaso)
            val etDescripcion = pasoView.findViewById<EditText>(R.id.etDescripcionPaso)
            val btnEliminar = pasoView.findViewById<ImageButton>(R.id.btnEliminarPaso)

            tvNumeroPaso.text = "${index + 1}"
            etDescripcion.setText(paso.descripcion)

            etDescripcion.setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) {
                    viewModel.pasos[index].descripcion = etDescripcion.text.toString()
                }
            }

            btnEliminar.setOnClickListener {
                ocultarTecladoYQuitarFoco()
                sincronizarDatosConViewModel()
                viewModel.eliminarPaso(index)
                renderPasos()
            }

            binding.layoutPasos.addView(pasoView)
        }
    }

    private fun ocultarTecladoYQuitarFoco() {
        val imm = requireContext().getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        val view = requireActivity().currentFocus
        view?.clearFocus()
        imm.hideSoftInputFromWindow(view?.windowToken, 0)
    }
}