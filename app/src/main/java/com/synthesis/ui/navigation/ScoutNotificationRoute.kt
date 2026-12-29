package com.synthesis.ui.navigation

/** Route only a well-formed NASA TOI catalogue target, never an arbitrary navigation string. */
internal object ScoutNotificationRoute {
    const val SCREEN_EXTRA = "open_screen"
    const val TIC_EXTRA = "target_tic_id"
    const val XILON = "xilon"

    fun parse(screen: String?, tic: String?): String? =
        tic?.takeIf { screen == XILON && it.matches(Regex("[1-9][0-9]{0,11}")) }
}
