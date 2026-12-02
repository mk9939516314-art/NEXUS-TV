package com.nexustv.player.domain

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object CountryResolver {
    private val iso: Set<String> = Locale.getISOCountries().toSet()
    private val names = ConcurrentHashMap<String, String>()
    private val byName: Map<String, String> by lazy { iso.associateBy { displayName(it).lowercase() } }
    private val ID_SUFFIX = Regex("""\.([A-Za-z]{2})(?:@[^.]*)?$""")

    private fun normalize(code: String): String = code.trim().uppercase().let { if (it == "UK") "GB" else it }

    /** Country from an explicit tvg-country attribute, else from the tvg-id suffix (e.g. "BBCOne.uk@SD"). */
    fun resolve(countryAttr: String?, tvgId: String?): String? {
        countryAttr?.split(';', ',')?.forEach { part ->
            val code = normalize(part)
            if (code in iso) return code
            byName[part.trim().lowercase()]?.let { return it }
        }
        val m = tvgId?.let { ID_SUFFIX.find(it.trim()) } ?: return null
        val code = normalize(m.groupValues[1])
        return code.takeIf { it in iso }
    }

    fun displayName(code: String): String = names.getOrPut(code) {
        Locale("", code).getDisplayCountry(Locale.ENGLISH).ifBlank { code }
    }

    fun flag(code: String): String {
        if (code.length != 2) return ""
        val c = code.uppercase()
        return String(Character.toChars(0x1F1E6 + (c[0] - 'A'))) + String(Character.toChars(0x1F1E6 + (c[1] - 'A')))
    }
}
