package com.synthesis.data.repository.xilon

/** NASA TAP orders TOI as text (e.g. 1049.01 < 105.01 < 1050.01), not Double. */
internal object PureTicToiPaging {
    const val PAGE_SIZE = 150
    const val MAX_PAGES_PER_TICK = 3
    private val format = Regex("[1-9][0-9]{0,8}\\.[0-9]{2}")

    fun query(fields: String, after: String?, pageSize: Int = PAGE_SIZE): String {
        require(after == null || format.matches(after))
        require(pageSize > 0)
        val seek = if (after == null) "" else " and toi > '$after'"
        return "select top $pageSize $fields from toi where tfopwg_disp in ('PC','APC','KP')" +
            " and pl_trandep > 0 and pl_orbper > 0$seek order by toi asc"
    }

    /** Advance over every raw row, not only rows eligible for UI after validation. */
    fun verifiedEnd(keys: List<String?>, after: String?, pageSize: Int = PAGE_SIZE): String? {
        require(keys.size <= pageSize)
        var previous = after
        keys.forEach { raw ->
            val key = requireNotNull(raw) { "NASA TOI page key missing" }
            require(format.matches(key) && (previous?.let { key > it } != false)) {
                "NASA TOI page is not strictly increasing"
            }
            previous = key
        }
        return previous
    }
    /** The historical polling route used a numeric cursor with a textual order.
     * Its legacy cursor is not a valid resume token for this exact route. */
    fun pollingQuery(fields:String, before:String?, pageSize:Int=12):String {
        require(before == null || format.matches(before))
        require(pageSize>0)
        val seek=if(before==null) "" else " and toi < '$before'"
        return "select top $pageSize $fields from toi where pl_trandep >= 300 and ra >= 0 and dec >= -90$seek order by toi desc"
    }

    /** Validate the entire raw response before consuming any prefix. In
     * descending order the consumed cursor is the final visited raw key. */
    fun verifiedDescendingKeys(keys:List<String?>,before:String?,pageSize:Int=12):List<String> {
        require(before == null || format.matches(before))
        require(keys.size<=pageSize)
        var previous=before
        return keys.map { raw ->
            val key=requireNotNull(raw) { "NASA TOI polling page key missing" }
            require(format.matches(key) && (previous?.let { key<it } != false)) {
                "NASA TOI polling page is not strictly decreasing"
            }
            previous=key
            key
        }
    }
}
