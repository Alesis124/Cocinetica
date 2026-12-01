package dam.moviles.cocinetica.modelo

import okhttp3.RequestBody
import retrofit2.Response
import retrofit2.http.*

interface CocineticaApi {

    @GET("crud/leer.php")
    suspend fun consultaTodosUsuarios(@Query("tabla") tabla: String = "Usuarios"): List<Usuario>

    @GET("crud/leer.php")
    suspend fun consultaUsuario(
        @Query("tabla") tabla: String = "Usuarios",
        @Query("id_usuario") id_usuario: Int
    ): Usuario

    @POST("crud/insertar.php")
    suspend fun insertarUsuario(@Body usuario: UsuarioInsertar): Response<Unit>

    @POST("crud/actualizar.php")
    suspend fun actualizarUsuario(@Body usuario: UsuarioActualizarRequest): Response<MensajeRespuesta>

    @POST("crud/borrar.php")
    suspend fun eliminarUsuario(@Body request: UsuarioBorrarRequest): Response<MensajeRespuesta>

    @GET("crud/leer.php")
    suspend fun consultaTodasRecetas(@Query("tabla") tabla: String = "Recetas"): List<Receta>

    @GET("crud/leer.php")
    suspend fun consultaUsuarioPorCorreo(
        @Query("tabla") tabla: String = "Usuarios",
        @Query("correo") correo: String
    ): Usuario

    @POST("crud/insertar.php")
    suspend fun insertarGuarda(@Body guardaRequest: GuardaRequest): Response<GenericResponse>

    @POST("crud/borrar.php")
    suspend fun eliminarGuarda(@Body guardaRequest: GuardaRequest): Response<GenericResponse>

    @GET("crud/leer.php")
    suspend fun obtenerRecetasGuardadas(
        @Query("tabla") tabla: String = "Guarda",
        @Query("id_usuario") idUsuario: Int
    ): List<Receta>

    @GET("crud/leer.php")
    suspend fun obtenerRecetasUsuario(
        @Query("tabla") tabla: String = "recetas",
        @Query("id_usuario") idUsuario: Int
    ): List<Receta>

    @GET("crud/leer.php")
    suspend fun leerRecetas(@Query("tabla") tabla: String = "recetas"): List<Receta>

    @GET("crud/leer.php")
    suspend fun leerComentarios(@Query("tabla") tabla: String = "comentarios"): List<Comentario>

    @GET("crud/leer.php")
    suspend fun consultaReceta(
        @Query("tabla") tabla: String = "Recetas",
        @Query("id_receta") id_receta: Int
    ): Receta

    @GET("crud/leer.php")
    suspend fun consultaIngredientes(
        @Query("tabla") tabla: String = "Ingredientes",
        @Query("id_receta") id_receta: Int
    ): List<Ingrediente>

    @GET("crud/leer.php")
    suspend fun consultaPasos(
        @Query("tabla") tabla: String = "Pasos",
        @Query("id_receta") id_receta: Int
    ): List<Paso>

    @GET("crud/leer.php")
    suspend fun getContienePorReceta(
        @Query("tabla") tabla: String = "contiene",
        @Query("id_receta") idReceta: Int
    ): List<Contiene>

    @GET("crud/leer.php")
    suspend fun getPasosPorReceta(
        @Query("tabla") tabla: String = "pasos",
        @Query("id_receta") idReceta: Int
    ): List<Paso>

    @GET("crud/leer.php")
    suspend fun getIngredientes(@Query("tabla") tabla: String = "ingredientes"): List<Ingrediente>

    @GET("crud/leer.php")
    suspend fun getUMs(@Query("tabla") tabla: String = "um"): List<UM>

    @GET("crud/leer.php")
    suspend fun leerValoraciones(@Query("tabla") tabla: String = "Valoraciones"): List<Valoracion>

    @GET("crud/leer.php")
    suspend fun leerComentarios(@Query("tabla") tabla: String = "comentarios", @Query("id_receta") idReceta: Int): List<Comentario>

    @GET("crud/leer.php")
    suspend fun obtenerComentariosPorReceta(
        @Query("tabla") tabla: String = "Comentarios",
        @Query("id_receta") idReceta: Int
    ): List<Comentario>

    @POST("crud/insertar.php")
    suspend fun insertarComentario(@Body comentarioRequest: ComentarioRequest): Response<GenericResponse>

    @POST("crud/borrar.php")
    suspend fun eliminarComentario(@Body cuerpo: RequestBody): Response<RespuestaApi>

    @POST("crud/actualizar.php")
    suspend fun actualizarValoracion(@Body body: RequestBody): Response<GenericResponse>

    @POST("crud/actualizar.php")
    suspend fun actualizarGenerico(@Body body: RequestBody): Response<GenericResponse>

    @POST("crud/insertar.php")
    suspend fun insertarGenerico(@Body body: RequestBody): Response<RecetaResponse>

    @GET("crud/leer.php")
    suspend fun buscarRecetas(
        @Query("tabla") tabla: String = "recetas",
        @Query("busqueda") texto: String
    ): List<Receta>

    @POST("crud/borrar.php")
    suspend fun eliminarReceta(@Body body: RequestBody): Response<GenericResponse>
}
