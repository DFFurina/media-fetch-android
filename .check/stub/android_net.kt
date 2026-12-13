package android.net

class Uri {
    fun getQueryParameter(key: String): String? = null
    fun toString2(): String = ""

    companion object {
        @JvmStatic
        fun parse(uriString: String): Uri = Uri()
    }
}
