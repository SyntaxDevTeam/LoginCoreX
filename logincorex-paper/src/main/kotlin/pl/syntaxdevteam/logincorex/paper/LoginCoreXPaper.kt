package pl.syntaxdevteam.logincorex.paper

import pl.syntaxdevteam.logincorex.paper.compatibility.VersionChecker
import pl.syntaxdevteam.logincorex.paper.compatibility.VersionCompatibility
import org.bukkit.plugin.java.JavaPlugin
import pl.syntaxdevteam.logincorex.paper.command.MutablePasswordCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableLogoutCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableMultiAccountCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableAccountInfoCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableMigrationAdminCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableAdminHelpCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableConsentCommandGateway
import pl.syntaxdevteam.logincorex.paper.command.MutableReloadCommandGateway
import org.bukkit.entity.Player
import org.bukkit.command.CommandSender
import pl.syntaxdevteam.logincorex.paper.loader.PluginInitializer
import pl.syntaxdevteam.core.logging.Logger
import pl.syntaxdevteam.message.MessageHandler

class LoginCoreXPaper : JavaPlugin() {
    lateinit var loggerX: Logger
        internal set
    lateinit var messageHandler: MessageHandler
        internal set

    val versionChecker = VersionChecker(this)
    val versionCompatibility by lazy {
        VersionCompatibility(versionChecker)
    }

    internal val authenticationCommandGateway = pl.syntaxdevteam.logincorex.paper.command.MutableAuthenticationCommandGateway()
    internal val passwordCommandGateway = MutablePasswordCommandGateway()
    internal val logoutCommandGateway = MutableLogoutCommandGateway()
    internal val multiAccountCommandGateway = MutableMultiAccountCommandGateway()
    internal val accountInfoCommandGateway = MutableAccountInfoCommandGateway()
    internal val migrationAdminCommandGateway = MutableMigrationAdminCommandGateway()
    internal val adminHelpCommandGateway = MutableAdminHelpCommandGateway()
    internal val reloadCommandGateway = MutableReloadCommandGateway()
    internal val consentCommandGateway = MutableConsentCommandGateway()
    @Volatile internal var enablePremiumLogin: ((Player) -> Unit)? = null
    @Volatile internal var unregister: ((Player) -> Unit)? = null
    internal var commandsRegistered = false
    internal fun resetMessages() {
        if (this::messageHandler.isInitialized &&
            runCatching { pl.syntaxdevteam.message.SyntaxMessages.messages }.getOrNull() === messageHandler) {
            pl.syntaxdevteam.message.SyntaxMessages.reset()
        }
    }
    private var initializer: PluginInitializer? = null

    internal fun isAuthenticated(player: Player): Boolean = initializer?.isAuthenticated(player) == true

    internal fun diagnosePremium(sender: CommandSender, username: String) {
        initializer?.diagnosePremium(sender, username)
    }

    /** roles.yml roles as logincorex.role.<role> (SyntaxCore role bundles); null while disabled. */
    private var roleBundles: pl.syntaxdevteam.core.permission.RoleBundles? = null

    /** /logincorex reload: reads roles.yml again. */
    internal fun reloadRoles() {
        roleBundles?.reload()
    }

    override fun onEnable() {
        val current = PluginInitializer(this)
        initializer = current
        current.onEnable()
        if (isEnabled) roleBundles = pl.syntaxdevteam.core.permission.RoleBundles(this, "logincorex").also { it.start() }
    }

    override fun onDisable() {
        roleBundles?.close()
        roleBundles = null
        initializer?.onDisable()
        initializer = null
    }
}
