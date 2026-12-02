package com.ingsis.permission.observability

/**
 * Para qué sirve un endpoint, en palabras: lo que dicen los logs al lado del método y la ruta, para que se lean
 * sin conocer la API. [path] es la ruta con sus variables entre llaves, como en los controllers.
 */
class Route(
    private val method: String,
    path: String,
    val description: String,
) {
    private val pattern = Regex(path.replace(Regex("\\{[^}]+}"), "[^/]+"))

    fun matches(
        method: String,
        path: String,
    ) = method == this.method && pattern.matches(path)
}

/** La descripción de la primera ruta que coincide, o null si ninguna. */
fun List<Route>.describe(
    method: String,
    path: String,
): String? = firstOrNull { it.matches(method, path) }?.description

/** Los endpoints de este servicio. */
val ROUTES =
    listOf(
        Route("POST", "/permissions", "otorgar un permiso"),
        Route("GET", "/permissions", "consultar el permiso de un usuario sobre un snippet"),
        Route("GET", "/permissions/snippets", "listar los snippets que puede ver un usuario"),
        Route("DELETE", "/permissions", "revocar los permisos de un snippet"),
    )
