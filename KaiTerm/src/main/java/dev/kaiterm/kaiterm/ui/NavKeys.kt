package dev.kaiterm.kaiterm.ui

import androidx.navigation3.runtime.NavKey
import dev.kaiterm.shared.ssh.FileTransferParams
import kotlinx.serialization.Serializable

@Serializable
sealed class KaiTermNavKey : NavKey {
    @Serializable
    data object Main : KaiTermNavKey()

    @Serializable
    data class Connect(val uuid: String? = null, val clone: Boolean = false) : KaiTermNavKey()

    @Serializable
    data class Terminal(val sessionId: String) : KaiTermNavKey()

    @Serializable
    data class TerminalWorkspace(
        val sessionIds: List<String>,
        val preferSplit: Boolean = false,
        val replicateInput: Boolean = false
    ) : KaiTermNavKey()

    @Serializable
    data class FileTransfer(val params: FileTransferParams) : KaiTermNavKey()

    @Serializable
    data object LocalTerminal : KaiTermNavKey()

    @Serializable
    data object Settings : KaiTermNavKey()

    @Serializable
    data object Runbooks : KaiTermNavKey()

    @Serializable data object AppearanceSettings : KaiTermNavKey()
    @Serializable data object TerminalSettings : KaiTermNavKey()
    @Serializable data object ConnectionSettings : KaiTermNavKey()
    @Serializable data object SecretsSettings : KaiTermNavKey()
    @Serializable data object SshSettings : KaiTermNavKey()
    @Serializable data object SftpSettings : KaiTermNavKey()
    @Serializable data object DatabaseSettings : KaiTermNavKey()
    @Serializable data object SqlActionsSettings : KaiTermNavKey()
    @Serializable data object FtpSettings : KaiTermNavKey()
    @Serializable data object ActionsSettings : KaiTermNavKey()
    @Serializable data object TunnelsSettings : KaiTermNavKey()
    @Serializable data object RunbooksSettings : KaiTermNavKey()
    @Serializable data object AiSettings : KaiTermNavKey()
    @Serializable data object Variables : KaiTermNavKey()
    @Serializable data object About : KaiTermNavKey()

    @Serializable
    data class NewCluster(val uuid: String? = null, val clone: Boolean = false) : KaiTermNavKey()

    @Serializable
    data object Fleetbook : KaiTermNavKey()

    @Serializable
    data object Sync : KaiTermNavKey()
}
