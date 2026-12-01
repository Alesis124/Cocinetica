package dam.moviles.cocinetica.modelo

import androidx.annotation.StringRes
import dam.moviles.cocinetica.R
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Etiquetas dietéticas. En la base de datos se guardan como texto separado por comas
 * en la columna Recetas.etiquetas (por ejemplo "vegano,sin_gluten").
 * Para añadir una etiqueta nueva basta con añadir una línea aquí y su texto en strings.xml.
 */
enum class Etiqueta(val clave: String, @StringRes val titulo: Int) {
    VEGANO("vegano", R.string.etiqueta_vegano),
    VEGETARIANO("vegetariano", R.string.etiqueta_vegetariano),
    SIN_GLUTEN("sin_gluten", R.string.etiqueta_sin_gluten),
    SIN_LACTOSA("sin_lactosa", R.string.etiqueta_sin_lactosa),
    SIN_PESCADO("sin_pescado", R.string.etiqueta_sin_pescado);

    companion object {
        fun desdeCsv(csv: String?): Set<Etiqueta> {
            if (csv.isNullOrBlank()) return emptySet()
            val claves = csv.split(",").map { it.trim() }
            return values().filter { it.clave in claves }.toSet()
        }

        fun aCsv(etiquetas: Collection<Etiqueta>): String =
            values().filter { it in etiquetas }.joinToString(",") { it.clave }
    }
}

fun Receta.etiquetasSet(): Set<Etiqueta> = Etiqueta.desdeCsv(etiquetas)

/** Fecha de subida en milisegundos, o null si la receta no la tiene (recetas antiguas). */
fun Receta.fechaMillis(): Long? = fecha_creacion?.let {
    try {
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).parse(it)?.time
    } catch (e: Exception) {
        null
    }
}
