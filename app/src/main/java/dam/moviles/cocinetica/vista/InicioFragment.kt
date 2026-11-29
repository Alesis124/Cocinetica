package dam.moviles.cocinetica.vista

import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.navigation.fragment.navArgs
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.navigation.NavigationBarView
import com.google.firebase.auth.FirebaseAuth
import dam.moviles.cocinetica.R
import dam.moviles.cocinetica.databinding.FragmentInicioBinding
import dam.moviles.cocinetica.modelo.CocineticaRepository
import dam.moviles.cocinetica.modelo.Receta
import dam.moviles.cocinetica.viewModel.InicioFragmenViewModel
import dam.moviles.cocinetica.viewModel.InicioFragmenViewModelFactory
import kotlinx.coroutines.launch

class InicioFragment : Fragment() {

    private lateinit var binding: FragmentInicioBinding
    private lateinit var viewModel: InicioFragmenViewModel
    private lateinit var recetaAdapter: RecetaAdapter
    private val args: InicioFragmentArgs by navArgs()

    private val recetasGuardadas = mutableSetOf<Int>()
    private var idUsuarioActual: Int? = null
    private val repository = CocineticaRepository()

    private var recetasOriginales: List<Receta> = emptyList()
    private var ordenActual = ORDEN_RECIENTES
    private var animarProximaCarga = true

    companion object {
        private const val ORDEN_RECIENTES = 0
        private const val ORDEN_DESTACADAS = 1
        private const val ORDEN_ANTIGUAS = 2
        private const val CUANTAS_NUEVAS = 3
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        binding = FragmentInicioBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        inicializarViewModel()
        inicializarBotones()
    }

    override fun onResume() {
        super.onResume()
        cargarDatosCompletos()
    }

    private fun inicializarViewModel() {
        val factory = InicioFragmenViewModelFactory(repository)
        viewModel = ViewModelProvider(this, factory)[InicioFragmenViewModel::class.java]

        viewModel.enVistaGrid.observe(viewLifecycleOwner) { enGrid ->
            if (!::recetaAdapter.isInitialized) return@observe

            if (enGrid) {
                binding.btnGrid.setImageResource(R.drawable.ic_view_list)
                binding.btnGrid.contentDescription = getString(R.string.cambiar_a_lista)
                val orientation = resources.configuration.orientation
                val spanCount = if (orientation == Configuration.ORIENTATION_LANDSCAPE) 4 else 2
                binding.recyclerViewRecetas.layoutManager = GridLayoutManager(requireContext(), spanCount)
            } else {
                binding.btnGrid.setImageResource(R.drawable.ic_view_grid)
                binding.btnGrid.contentDescription = getString(R.string.cambiar_a_cuadricula)
                binding.recyclerViewRecetas.layoutManager = LinearLayoutManager(requireContext())
            }
            recetaAdapter.cambiarVista(enGrid)
        }

    }

    private fun actualizarLayoutSegunVista() {
        val enGrid = viewModel.enVistaGrid.value ?: false
        val orientation = resources.configuration.orientation
        val spanCount = if (orientation == Configuration.ORIENTATION_LANDSCAPE) 4 else 2

        if (enGrid) {
            binding.btnGrid.setImageResource(R.drawable.ic_view_list)
            binding.btnGrid.contentDescription = getString(R.string.cambiar_a_lista)
            binding.recyclerViewRecetas.layoutManager = GridLayoutManager(requireContext(), spanCount)
        } else {
            binding.btnGrid.setImageResource(R.drawable.ic_view_grid)
            binding.btnGrid.contentDescription = getString(R.string.cambiar_a_cuadricula)
            binding.recyclerViewRecetas.layoutManager = LinearLayoutManager(requireContext())
        }

        if (::recetaAdapter.isInitialized) {
            recetaAdapter.cambiarVista(enGrid)
        }
    }

    private fun cargarDatosCompletos() {
        val email = FirebaseAuth.getInstance().currentUser?.email ?: return

        lifecycleScope.launch {
            try {
                val usuario = repository.consultaUsuarioPorCorreo(email)
                idUsuarioActual = usuario.id_usuario

                val guardadas = repository.obtenerRecetasGuardadas(idUsuarioActual!!)
                recetasGuardadas.clear()
                recetasGuardadas.addAll(guardadas.map { it.id_receta })

                recetasOriginales = repository.consultaTodasRecetas()
                val recetas = ordenar(recetasOriginales)

                recetaAdapter = RecetaAdapter(
                    recetas.toMutableList(),
                    viewModel.enVistaGrid.value ?: false,
                    recetasGuardadas,
                    idUsuarioActual,
                    usuario.usuario,
                    onGuardarClick = { receta, estaGuardada ->
                        onGuardarClick(receta, estaGuardada)
                        true
                    },
                    onVerClick = { receta ->
                        lifecycleScope.launch {
                            try {
                                // Se navega al instante: la pantalla de detalle ya muestra su propia carga
                                val recetaActualizada = receta
                                val action = InicioFragmentDirections.actionInicioFragmentToVerRecetaFragment(recetaActualizada.id_receta, "inicio")
                                findNavController().navigate(action)
                            } catch (e: Exception) {
                                // Elimina del RecyclerView si ya no existe
                                val index = recetaAdapter.recetas.indexOfFirst { it.id_receta == receta.id_receta }
                                if (index != -1) {
                                    recetaAdapter.recetas.removeAt(index)
                                    recetaAdapter.notifyItemRemoved(index)
                                    Toast.makeText(requireContext(), "La receta ya no está disponible y se ha eliminado de la lista", Toast.LENGTH_SHORT).show()
                                }
                                Log.e("InicioFragment", "Receta eliminada remotamente: ${e.message}")
                            }
                        }
                    },
                    onEliminarClick = { idReceta ->
                        confirmarYEliminarReceta(idReceta)
                    }


                )

                recetaAdapter.idsNuevos = calcularNuevas(recetasOriginales)
                binding.recyclerViewRecetas.adapter = recetaAdapter
                actualizarLayoutSegunVista()
                binding.layoutVacio.visibility = if (recetasOriginales.isEmpty()) View.VISIBLE else View.GONE
                if (animarProximaCarga) {
                    binding.recyclerViewRecetas.scheduleLayoutAnimation()
                    animarProximaCarga = false
                }

            } catch (e: Exception) {
                Log.e("InicioFragment", "Error al cargar datos: ${e.message}")
                Toast.makeText(requireContext(), "Error al cargar recetas", Toast.LENGTH_LONG).show()
            } finally {
                binding.swipeRefresh.isRefreshing = false
            }
        }
    }

    /** Destacadas = mejor valoradas. Recientes/antiguas = por orden de subida (id de receta). */
    private fun ordenar(lista: List<Receta>): List<Receta> = when (ordenActual) {
        ORDEN_DESTACADAS -> lista.sortedWith(
            compareByDescending<Receta> { it.valoracion.toFloatOrNull() ?: 0f }
                .thenByDescending { it.id_receta }
        )
        ORDEN_ANTIGUAS -> lista.sortedBy { it.id_receta }
        else -> lista.sortedByDescending { it.id_receta }
    }

    /** Las últimas recetas subidas se marcan como NUEVA. */
    private fun calcularNuevas(lista: List<Receta>): Set<Int> =
        lista.map { it.id_receta }.sortedDescending().take(CUANTAS_NUEVAS).toSet()

    private fun cambiarOrden(nuevo: Int) {
        if (ordenActual == nuevo) return
        ordenActual = nuevo
        if (!::recetaAdapter.isInitialized) return
        recetaAdapter.actualizarRecetas(ordenar(recetasOriginales))
        binding.recyclerViewRecetas.scrollToPosition(0)
        binding.recyclerViewRecetas.scheduleLayoutAnimation()
    }

    private fun onGuardarClick(receta: Receta, estaGuardada: Boolean) {
        val idUsuario = idUsuarioActual ?: return
        lifecycleScope.launch {
            val resultado = if (estaGuardada) {
                repository.eliminarRecetaGuardada(idUsuario, receta.id_receta)
            } else {
                repository.agregarRecetaGuardada(idUsuario, receta.id_receta)
            }

            requireActivity().runOnUiThread {
                if (resultado) {
                    if (estaGuardada) {
                        recetasGuardadas.remove(receta.id_receta)
                    } else {
                        recetasGuardadas.add(receta.id_receta)
                    }
                    recetaAdapter.notifyItemChanged(recetaAdapter.recetas.indexOfFirst { it.id_receta == receta.id_receta })
                } else {
                    Toast.makeText(requireContext(), "Error al actualizar guardados", Toast.LENGTH_SHORT).show()
                }

            }
        }
    }

    private fun inicializarBotones() {
        binding.chipRecientes.setOnCheckedChangeListener { _, marcado -> if (marcado) cambiarOrden(ORDEN_RECIENTES) }
        binding.chipDestacadas.setOnCheckedChangeListener { _, marcado -> if (marcado) cambiarOrden(ORDEN_DESTACADAS) }
        binding.chipAntiguas.setOnCheckedChangeListener { _, marcado -> if (marcado) cambiarOrden(ORDEN_ANTIGUAS) }

        binding.swipeRefresh.setColorSchemeResources(R.color.colorPrimary)
        binding.swipeRefresh.setProgressBackgroundColorSchemeResource(R.color.card_surface)
        binding.swipeRefresh.setOnRefreshListener {
            animarProximaCarga = true
            cargarDatosCompletos()
        }

        binding.recyclerViewRecetas.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 8) binding.fabAgregar.hide() else if (dy < -8) binding.fabAgregar.show()
            }
        })

        binding.fabAgregar.setOnClickListener {
            findNavController().navigate(R.id.action_inicioFragment_to_creaRecetaFragment)
        }

        binding.btnGrid.setOnClickListener {
            viewModel.toggleVista()
        }

        binding.bottomNav.selectedItemId = R.id.nav_home
        binding.bottomNav.setOnItemSelectedListener(NavigationBarView.OnItemSelectedListener { item ->
            when (item.itemId) {
                R.id.nav_home -> true
                R.id.nav_search -> {
                    findNavController().navigate(R.id.action_inicioFragment_to_busquedaFragment)
                    true
                }
                R.id.nav_book -> {
                    findNavController().navigate(R.id.action_inicioFragment_to_guardadosFragment)
                    true
                }
                R.id.nav_profile -> {

                    val action = InicioFragmentDirections.actionInicioFragmentToCuentaFragment(args.tab)
                    findNavController().navigate(action)
                    true
                }
                else -> false
            }
        })
    }

    private fun confirmarYEliminarReceta(idReceta: Int) {
        val builder = androidx.appcompat.app.AlertDialog.Builder(requireContext())
        builder.setTitle("Confirmar eliminación")
        builder.setMessage("¿Estás seguro de que quieres eliminar esta receta?")

        builder.setPositiveButton("Sí") { dialog, _ ->
            dialog.dismiss()
            eliminarReceta(idReceta)
        }

        builder.setNegativeButton("No") { dialog, _ ->
            dialog.dismiss()
        }

        val dialog = builder.create()
        dialog.show()
    }

    private fun eliminarReceta(idReceta: Int) {
        lifecycleScope.launch {
            try {
                val resultado = repository.eliminarReceta(idReceta)
                if (resultado) {
                    val index = recetaAdapter.recetas.indexOfFirst { it.id_receta == idReceta }
                    if (index != -1) {
                        recetaAdapter.eliminarRecetaPorIndex(index)
                        Toast.makeText(requireContext(), "Receta eliminada", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    Toast.makeText(requireContext(), "No se pudo eliminar", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(requireContext(), "Error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }


}
