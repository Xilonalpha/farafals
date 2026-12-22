package com.synthesis

/**
 * Identity of the running exporter/receipt writer, not a reconstruction of
 * historical analysis software. A dirty checkout's HEAD is merely its base;
 * no exact revision is asserted unless the checkout is clean.
 */
object AppBuildIdentity {
    data class Identity(
        val versionName: String,
        val versionCode: Int,
        val applicationId: String,
        val head: String?,
        val sourceState: String,
    ) {
        val exactCommit: String? get() =
            head?.takeIf { sourceState == "CLEAN" && it.matches(Regex("[0-9a-f]{40}")) }
        fun fields(): Map<String, String?> = linkedMapOf(
            "app_version_name" to versionName,
            "app_version_code" to versionCode.takeIf { it >= 0 }?.toString(),
            "app_application_id" to applicationId,
            "source_git_head" to head,
            "source_git_state" to sourceState,
            "source_exact_git_commit" to exactCommit,
        )
        fun label(): String = "v$versionName ($versionCode) | $sourceState | HEAD ${head ?: "UNKNOWN"}"
    }

    val current = Identity(
        BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE, BuildConfig.APPLICATION_ID,
        BuildConfig.SOURCE_GIT_HEAD.takeIf { it.matches(Regex("[0-9a-f]{40}")) },
        BuildConfig.SOURCE_GIT_STATE
    )
}
