package dam.moviles.cocinetica.modelo

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.ResponseBody.Companion.toResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import org.json.JSONObject
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

class CocineticaRepository {
    companion object {
        private var cacheUsuario: Usuario? = null
        private var cacheCorreo: String? = null
        private var cacheMomento = 0L
    }

    val cocineticaApi: CocineticaApi

    init {
        val moshi = Moshi.Builder()
            .add(KotlinJsonAdapterFactory())
            .build()

        val logging = HttpLoggingInterceptor().apply {
            level = HttpLoggingInterceptor.Level.BODY
        }

        // Interceptor to strip any PHP warnings/HTML output before JSON body starts ({ or [)
        val phpWarningCleanerInterceptor = Interceptor { chain ->
            val response = chain.proceed(chain.request())
            val body = response.body
            if (body != null) {
                val rawJson = body.string()
                val jsonStartIndex = rawJson.indexOfFirst { it == '{' || it == '[' }
                val cleanedJson = if (jsonStartIndex != -1) {
                    rawJson.substring(jsonStartIndex)
                } else {
                    rawJson
                }
                val contentType = body.contentType()
                val newBody = cleanedJson.toResponseBody(contentType)
                response.newBuilder().body(newBody).build()
            } else {
                response
            }
        }

        val client = OkHttpClient.Builder()
            .addInterceptor(logging)
            .addInterceptor(phpWarningCleanerInterceptor)
            .build()

        val moshiConverterFactory = MoshiConverterFactory.create(moshi).asLenient()

        cocineticaApi = Retrofit.Builder()
            .baseUrl("https://api.alesis.es/API/")
            .client(client)
            .addConverterFactory(moshiConverterFactory)
            .build()
            .create(CocineticaApi::class.java)
    }

    suspend fun consultaTodosUsuarios(): List<Usuario> = cocineticaApi.consultaTodosUsuarios()

    suspend fun consultaUsuario(id_usuario: Int): Usuario =
        cocineticaApi.consultaUsuario("Usuarios", id_usuario)

    suspend fun consultarUsuarios(query: String?) =
        if (query == null) consultaTodosUsuarios()
        else consultaTodosUsuarios().filter { it.correo.contains(query, ignoreCase = true) }

    suspend fun insertarUsuario(usuario: UsuarioInsertar): Response<Unit> {
        return cocineticaApi.insertarUsuario(usuario)
    }

    suspend fun actualizarUsuario(usuario: Usuario): Response<MensajeRespuesta> {
        invalidarCacheUsuario()
        val request = UsuarioActualizarRequest(
            id_usuario = usuario.id_usuario,
            correo = usuario.correo,
            usuario = usuario.usuario,
            descripcion = usuario.descripcion,
            imagen = usuario.imagen ?: ""
        )
        val respuesta = cocineticaApi.actualizarUsuario(request)
        invalidarCacheUsuario()
        return respuesta
    }

    suspend fun eliminarUsuario(idUsuario: Int): Response<MensajeRespuesta> {
        val request = UsuarioBorrarRequest(id_usuario = idUsuario)
        return cocineticaApi.eliminarUsuario(request)
    }

    suspend fun consultaTodasRecetas(): List<Receta> = cocineticaApi.consultaTodasRecetas()

    suspend fun consultaUsuarioPorCorreo(correo: String): Usuario {
        // Cada pantalla pedía el usuario conectado al servidor (2-5 s cada vez). Se guarda 2 minutos.
        val guardado = cacheUsuario
        if (guardado != null && cacheCorreo == correo &&
            System.currentTimeMillis() - cacheMomento < 120_000
        ) return guardado

        val usuario = cocineticaApi.consultaUsuarioPorCorreo(correo = correo)
        cacheCorreo = correo
        cacheUsuario = usuario
        cacheMomento = System.currentTimeMillis()
        return usuario
    }

    fun invalidarCacheUsuario() {
        cacheUsuario = null
        cacheCorreo = null
    }

    suspend fun agregarRecetaGuardada(idUsuario: Int, idReceta: Int): Boolean {
        val request = GuardaRequest(id_usuario = idUsuario, id_receta = idReceta)
        val response = cocineticaApi.insertarGuarda(request)
        return response.isSuccessful && response.body()?.mensaje == "Insertado correctamente"
    }

    suspend fun eliminarRecetaGuardada(idUsuario: Int, idReceta: Int): Boolean {
        val request = GuardaRequest(id_usuario = idUsuario, id_receta = idReceta)
        val response = cocineticaApi.eliminarGuarda(request)
        return response.isSuccessful && response.body()?.mensaje == "Borrado correctamente"
    }

    suspend fun obtenerRecetasGuardadas(idUsuario: Int): List<Receta> {
        return cocineticaApi.obtenerRecetasGuardadas(idUsuario = idUsuario)
    }

    suspend fun obtenerRecetasUsuario(idUsuario: Int): List<Receta> {
        return cocineticaApi.obtenerRecetasUsuario(idUsuario = idUsuario)
    }

    suspend fun obtenerComentariosUsuario(idUsuario: Int): List<Comentario> {
        return cocineticaApi.leerComentarios().filter { it.id_usuario == idUsuario }
    }

    suspend fun consultaRecetaPorId(idReceta: Int): Receta {
        return cocineticaApi.consultaReceta(id_receta = idReceta)
    }

    suspend fun consultaIngredientes(idReceta: Int): List<Ingrediente> {
        return cocineticaApi.consultaIngredientes(id_receta = idReceta)
    }

    suspend fun consultaPasos(idReceta: Int): List<Paso> {
        return cocineticaApi.consultaPasos(id_receta = idReceta)
    }

    suspend fun obtenerIngredientes(): List<Ingrediente> = cocineticaApi.getIngredientes()
    suspend fun obtenerUM(): List<UM> = cocineticaApi.getUMs()
    suspend fun obtenerContienePorReceta(idReceta: Int): List<Contiene> = cocineticaApi.getContienePorReceta("contiene", idReceta)
    suspend fun obtenerPasosPorReceta(idReceta: Int): List<Paso> = cocineticaApi.getPasosPorReceta("pasos", idReceta)
    suspend fun leerValoraciones(): List<Valoracion> = cocineticaApi.leerValoraciones()
    suspend fun obtenerComentariosPorReceta(idReceta: Int): List<Comentario> = cocineticaApi.leerComentarios("comentarios", idReceta)

    suspend fun obtenerValoracionesComentarios(idReceta: Int): Map<Int, Int> {
        val comentarios = obtenerComentariosPorReceta(idReceta)
        val valoraciones = leerValoraciones()

        return comentarios.mapNotNull { comentario ->
            valoraciones.find {
                it.id_usuario == comentario.id_usuario && it.id_receta == comentario.id_receta
            }?.let { comentario.id_comentario to it.valoracion }
        }.toMap()
    }



    suspend fun obtenerUsuarios(): List<Usuario> = cocineticaApi.consultaTodosUsuarios()

    suspend fun insertarComentario(comentarioRequest: ComentarioRequest): Response<GenericResponse> {
        return cocineticaApi.insertarComentario(comentarioRequest)
    }

    suspend fun eliminarComentario(idComentario: Int): Response<RespuestaApi> {
        val json = JSONObject()
        json.put("tabla", "Comentarios")
        json.put("id_comentario", idComentario)

        val body = json.toString().toRequestBody("application/json".toMediaType())
        return cocineticaApi.eliminarComentario(body)
    }

    suspend fun insertarOActualizarValoracionExistente(
        idUsuario: Int,
        idReceta: Int,
        valoracionInt: Int
    ): Boolean {
        val todasValoraciones = leerValoraciones()
        val existente = todasValoraciones.find { it.id_usuario == idUsuario && it.id_receta == idReceta }

        return if (existente != null) {

            val json = JSONObject().apply {
                put("tabla", "Valoraciones")
                put("id_valoracion", existente.id_valoracion)
                put("id_usuario", idUsuario)
                put("id_receta", idReceta)
                put("valoracion", valoracionInt)
            }

            val body = json.toString().toRequestBody("application/json".toMediaType())
            val response = cocineticaApi.actualizarValoracion(body)
            response.isSuccessful
        } else {

            val json = JSONObject().apply {
                put("tabla", "Valoraciones")
                put("id_usuario", idUsuario)
                put("id_receta", idReceta)
                put("valoracion", valoracionInt)
            }

            val body = json.toString().toRequestBody("application/json".toMediaType())
            val response = cocineticaApi.insertarGenerico(body)
            response.isSuccessful
        }
    }
    suspend fun actualizarMediaValoracionDeReceta(idReceta: Int): Boolean {
        return try {
            val valoraciones = cocineticaApi.leerValoraciones("Valoraciones")
                .filter { it.id_receta == idReceta }

            // Sin valoraciones la media es 0 (antes se dejaba el valor antiguo sin tocar)
            val media = if (valoraciones.isNotEmpty()) valoraciones.map { it.valoracion }.average() else 0.0

            val json = JSONObject().apply {
                put("tabla", "Recetas")
                put("id_receta", idReceta)
                put("valoracion", media)
            }

            val body = json.toString().toRequestBody("application/json".toMediaType())
            val response = cocineticaApi.actualizarValoracion(body)

            response.isSuccessful && response.body()?.error == null
        } catch (e: Exception) {
            e.printStackTrace()
            false
        }
    }

    suspend fun buscarRecetas(texto: String): List<Receta> {
        return cocineticaApi.buscarRecetas("recetas", texto)
    }

    suspend fun insertarRecetaCompleta(
        recetaBase: Receta,
        ingredientes: List<Contiene>,
        pasos: List<String>
    ): Int? {
        val recetaJson = JSONObject().apply {
            put("tabla", "Recetas")
            put("nombre", recetaBase.nombre)
            put("duracion", recetaBase.duracion)
            put("valoracion", recetaBase.valoracion)
            put("imagen", recetaBase.imagen)
            put("id_usuario", recetaBase.id_usuario)
            put("etiquetas", recetaBase.etiquetas ?: "")
        }
        val body = recetaJson.toString().toRequestBody("application/json".toMediaType())

        val response = cocineticaApi.insertarGenerico(body)

        if (!response.isSuccessful) return null

        val RecetaResponse = response.body() ?: return null



        val idReceta = RecetaResponse.id_receta ?: return null


        for (contiene in ingredientes) {
            val ingJson = JSONObject().apply {
                put("tabla", "Contiene")
                put("id_receta", idReceta)
                put("id_ingrediente", contiene.id_ingrediente)
                put("id_um", contiene.id_um)
                put("cantidad", contiene.cantidad)
            }
            val ingBody = ingJson.toString().toRequestBody("application/json".toMediaType())
            cocineticaApi.insertarGenerico(ingBody)
        }


        for (textoPaso in pasos) {
            val pasoJson = JSONObject().apply {
                put("tabla", "Pasos")
                put("id_receta", idReceta)
                put("texto", textoPaso)
            }
            val pasoBody = pasoJson.toString().toRequestBody("application/json".toMediaType())
            cocineticaApi.insertarGenerico(pasoBody)
        }

        return idReceta
    }


    suspend fun obtenerOInsertarIngrediente(nombre: String): Int {
        val nombreLimpio = nombre.trim()


        val ingredientes = cocineticaApi.getIngredientes()
        val existente = ingredientes.find { it.nombre.equals(nombreLimpio, ignoreCase = true) }


        if (existente != null) return existente.id_ingrediente


        val json = JSONObject().apply {
            put("tabla", "Ingredientes")
            put("nombre", nombreLimpio)
        }
        val body = json.toString().toRequestBody("application/json".toMediaType())
        val response = cocineticaApi.insertarGenerico(body)

        if (!response.isSuccessful) throw Exception("Error insertando ingrediente: $nombreLimpio")


        val actualizados = cocineticaApi.getIngredientes()
        return actualizados.find { it.nombre.equals(nombreLimpio, ignoreCase = true) }?.id_ingrediente
            ?: throw Exception("Ingrediente insertado pero no encontrado: $nombreLimpio")
    }

    suspend fun eliminarReceta(idReceta: Int): Boolean {
        val json = JSONObject().apply {
            put("tabla", "Recetas")
            put("id_receta", idReceta)
        }
        val body = json.toString().toRequestBody("application/json".toMediaType())
        val response = cocineticaApi.eliminarReceta(body)
        return response.isSuccessful && response.body()?.mensaje == "Borrado correctamente"
    }









    // ---------------------------------------------------------------------------------
    // EDICIÓN DE RECETAS (usa los endpoints que ya existen en tu API: actualizar/insertar/borrar)
    // ---------------------------------------------------------------------------------

    private fun cuerpoJson(json: JSONObject) =
        json.toString().toRequestBody("application/json".toMediaType())

    private suspend fun actualizarFila(json: JSONObject): Boolean {
        val r = cocineticaApi.actualizarGenerico(cuerpoJson(json))
        return r.isSuccessful && r.body()?.error == null
    }

    private suspend fun insertarFila(json: JSONObject): Boolean {
        val r = cocineticaApi.insertarGenerico(cuerpoJson(json))
        return r.isSuccessful && r.body()?.error == null
    }

    private suspend fun borrarFila(json: JSONObject): Boolean {
        val r = cocineticaApi.eliminarReceta(cuerpoJson(json))
        return r.isSuccessful && r.body()?.error == null
    }

    private fun jsonContiene(tabla: String, c: Contiene) = JSONObject().apply {
        put("tabla", tabla)
        put("id_receta", c.id_receta)
        put("id_ingrediente", c.id_ingrediente)
        put("id_um", c.id_um)
        put("cantidad", c.cantidad)
    }

    /**
     * Actualiza una receta y sus ingredientes y pasos comparando lo que había con lo que hay ahora.
     * @param imagenBase64 null = no se toca la imagen
     * @param pasosNuevos pares (idPaso, texto); idPaso = 0 significa paso nuevo
     * @return true si todo se guardó bien
     */
    suspend fun actualizarRecetaCompleta(
        idReceta: Int,
        nombre: String,
        duracion: Int,
        imagenBase64: String?,
        etiquetas: String,
        ingredientesAntes: List<Contiene>,
        ingredientesNuevos: List<Contiene>,
        pasosAntes: List<Paso>,
        pasosNuevos: List<Pair<Int, String>>
    ): Boolean {
        var todoOk = true

        // 1) Datos de la receta
        val receta = JSONObject().apply {
            put("tabla", "Recetas")
            put("id_receta", idReceta)
            put("nombre", nombre)
            put("duracion", duracion)
            put("etiquetas", etiquetas)
            if (!imagenBase64.isNullOrEmpty()) put("imagen", imagenBase64)
        }
        if (!actualizarFila(receta)) return false

        // 2) Ingredientes. La clave de Contiene es (receta, ingrediente, unidad), así que se
        //    trabaja ingrediente a ingrediente.
        val antes = ingredientesAntes.groupBy { it.id_ingrediente }
        val ahora = ingredientesNuevos.groupBy { it.id_ingrediente }
        for (idIng in (antes.keys + ahora.keys)) {
            val filasAntes = antes[idIng].orEmpty()
            val filasAhora = ahora[idIng].orEmpty()
            val igual = filasAntes.size == filasAhora.size &&
                filasAntes.all { a -> filasAhora.any { b -> b.id_um == a.id_um && b.cantidad == a.cantidad } }
            if (igual) continue

            if (filasAntes.size == 1 && filasAhora.size == 1) {
                // Caso habitual: cambió la cantidad o la unidad. Una sola sentencia, sin riesgo.
                if (!actualizarFila(jsonContiene("Contiene", filasAhora[0]))) todoOk = false
            } else {
                if (filasAntes.isNotEmpty()) {
                    val borrar = JSONObject().apply {
                        put("tabla", "Contiene")
                        put("id_receta", idReceta)
                        put("id_ingrediente", idIng)
                    }
                    if (!borrarFila(borrar)) { todoOk = false; continue }
                }
                for (fila in filasAhora) {
                    if (!insertarFila(jsonContiene("Contiene", fila))) todoOk = false
                }
            }
        }

        // 3) Pasos
        val idsAhora = pasosNuevos.map { it.first }.toSet()
        for ((idPaso, texto) in pasosNuevos) {
            if (idPaso == 0) {
                val nuevo = JSONObject().apply {
                    put("tabla", "Pasos"); put("id_receta", idReceta); put("texto", texto)
                }
                if (!insertarFila(nuevo)) todoOk = false
            } else {
                val textoAntes = pasosAntes.firstOrNull { it.id_paso == idPaso }?.texto
                if (textoAntes != texto) {
                    val cambio = JSONObject().apply {
                        put("tabla", "Pasos"); put("id_paso", idPaso)
                        put("id_receta", idReceta); put("texto", texto)
                    }
                    if (!actualizarFila(cambio)) todoOk = false
                }
            }
        }
        for (paso in pasosAntes) {
            if (paso.id_paso !in idsAhora) {
                val borrar = JSONObject().apply { put("tabla", "Pasos"); put("id_paso", paso.id_paso) }
                if (!borrarFila(borrar)) todoOk = false
            }
        }
        return todoOk
    }
}
