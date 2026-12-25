package app.vega.browser.data

/** A saved login: one per site, the last username and password typed into its login form. */
data class Credential(
    val site: String,
    val username: String,
    val password: String,
    val updatedAt: Long
)

/** Pure list operations on saved logins, keyed by site. */
object Credentials {

    fun find(list: List<Credential>, site: String): Credential? = list.firstOrNull { it.site == site }

    /** Replace the site's entry in place, or prepend a new one. */
    fun upsert(list: List<Credential>, credential: Credential): List<Credential> =
        if (list.any { it.site == credential.site }) {
            list.map { if (it.site == credential.site) credential else it }
        } else {
            listOf(credential) + list
        }

    fun remove(list: List<Credential>, site: String): List<Credential> =
        list.filterNot { it.site == site }

    /** Whether a login is worth keeping: a site and a password, never a blank one. */
    fun isSavable(site: String, password: String): Boolean =
        site.isNotBlank() && password.isNotEmpty() && password.length <= MAX_PASSWORD
}

private const val MAX_PASSWORD = 512
