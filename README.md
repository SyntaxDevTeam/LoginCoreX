<div align="center">

# LoginCoreX

### Secure Identity. Trusted Access.

**LoginCoreX — Authentication & Identity Protection System.**


<p>
    <a href="#-download"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3.2.0/assets/cozy/supported/paper_vector.svg" alt="Supports Paper" height="56"></a>
    <a href="#-download"><img src="https://github.com/SyntaxDevTeam/PunisherX/raw/main/assets/badges/folia.svg" alt="Supports Folia" height="56"></a>
    <a href="#-download"><img src="https://cdn.jsdelivr.net/npm/@intergrav/devins-badges@3.2.0/assets/cozy/supported/purpur_vector.svg" alt="Supports Purpur" height="56"></a>
</p>

[![Build](https://github.com/SyntaxDevTeam/LoginCoreX/actions/workflows/buildexplorer.yml/badge.svg)](https://github.com/SyntaxDevTeam/LoginCoreX/actions/workflows/buildexplorer.yml) [![Issues](https://img.shields.io/github/issues/SyntaxDevTeam/LoginCoreX)](https://github.com/SyntaxDevTeam/LoginCoreX/issues) [![Last commit](https://img.shields.io/github/last-commit/SyntaxDevTeam/LoginCoreX)](https://github.com/SyntaxDevTeam/LoginCoreX/commits) [![Java 25](https://img.shields.io/badge/Java-25-orange)](docs/WIKI/EN/Compatibility.md) [![License MIT](https://img.shields.io/badge/License-MIT-green)](LICENSE)

**[📦 Download](#-download) · [📚 WIKI EN](docs/WIKI/EN/Home.md) · [📚 WIKI PL](docs/WIKI/Home.md) · [⚙️ Installation](docs/WIKI/EN/Installation.md) · [💬 Support](https://github.com/SyntaxDevTeam/LoginCoreX/issues)**

</div>

---

LoginCoreX is an advanced authentication and identity protection system for Minecraft servers.

Designed for Paper and Velocity, it provides secure player registration, authentication, premium account verification, identity protection, and session management.

## Recommended use

LoginCoreX protects server access through authentication, account security and identity verification. Keep native Minecraft authentication enabled (`online-mode=true`) at the public entry point whenever possible. Where native authentication is not performed by the server (`online-mode=false`), LoginCoreX assumes responsibility for server-account authentication and access control, including official Minecraft session verification for protected usernames. Failed verification denies access. A server-account password is not proof of Minecraft ownership or a substitute for a valid game license.

**Current compatibility:** the standalone Paper module does not yet support native `online-mode=true`; it fails closed during initialization in that mode. Keep native authentication enabled if you do not need the plugin's managed authentication mode. For proxy deployments, distinguish the public entry point from the private backend; see the installation and Velocity guides.

We do not support piracy. Use a licensed copy of Minecraft: Java Edition and buy the game from the official store. [Minecraft.net](https://www.minecraft.net/en-us/store/minecraft-java-bedrock-edition-pc)

## ✨ Why LoginCoreX?

- **Server-account authentication.** By default, players register and authenticate through an in-game password dialog, without placing passwords in commands or chat.
- **Verified Minecraft identity protection.** Officially owned usernames are checked against the Minecraft session; signed-in players with a verified session can enable passwordless login with `/premium`. Failed verification of a protected username denies access.
- **World protection before login.** PRE_AUTH isolation blocks movement, interactions, inventory actions, combat, chat, and unauthorized commands.
- **Abuse prevention.** Limits on connections, password attempts, registrations, and reconnects help control bots and brute-force attempts.
- **Passwords protected with Argon2id.** Password changes and administrative resets use forms, and important operations are recorded in the audit log.
- **Administrative tools.** Account reports, session status, security history, and account links through shared IP addresses, with separate permissions for sensitive data.
- **Messages in your style.** Language files, MiniMessage formatting, and message handling through MessageHandler.
- **Database choice.** SQLite for a simple start, plus MySQL, MariaDB, and PostgreSQL configuration.
- **Server ecosystem integrations.** CleanerX checks username policy, PunisherX provides punishment information, and controlled UUID migration helps keep player data associated with the correct identity.

[Explore all features →](docs/WIKI/EN/Features.md)

## 📦 Download

**[Browse LoginCoreX builds →](https://github.com/SyntaxDevTeam/LoginCoreX/actions)**

Select a successful packaging workflow run and download the appropriate artifact from its **Artifacts** section. GitHub Actions artifact downloads require signing in to GitHub; availability depends on the retention period.

| Distribution | Where to install it |
| --- | --- |
| **LoginCoreX Paper** | The `plugins` folder on your Paper or Purpur server; choose the JAR matching your Minecraft version |
| **LoginCoreX Velocity** | The `plugins` folder on your Velocity proxy, alongside the Paper module on the backend |

See the [installation guide](docs/WIKI/EN/Installation.md) for artifact selection and building from source. Java 25 and platform requirements are covered in [Compatibility](docs/WIKI/EN/Compatibility.md).

## ⚙️ Quick start

Start by reviewing [authentication mode compatibility](docs/WIKI/EN/Compatibility.md#authentication-modes). Do not disable native Minecraft authentication simply to install a plugin. The steps below apply to a supported deployment where LoginCoreX manages authentication.

1. Prepare a test server with Java 25 and back up your data.
2. Stop the server and place the appropriate JAR in `plugins`.
3. Review your existing authentication topology against the [installation guide](docs/WIKI/EN/Installation.md). Do not change authentication settings until you have confirmed compatibility.
4. Start the server and check the console for LoginCoreX readiness. The plugin creates its configuration and SQLite database.
5. Customize `plugins/LoginCoreX/config.yml`, messages, and your privacy policy URL. Restart the server.
6. Test registration, repeat login, reconnecting without a password form after using `/premium` with a verified account, and isolation before authentication. Verify that an unverified session is denied access to a protected Minecraft username.

Only open an `online-mode=false` server to players when authentication protection is working. For proxy networks, follow the [separate Velocity guide](docs/WIKI/EN/Velocity.md), covering forwarding and backend protection.

**[Full installation walkthrough →](docs/WIKI/EN/Installation.md)**

## 🎮 Commands at a glance

| Command | Purpose |
| --- | --- |
| `/premium` | Enable sign-in through your verified Minecraft session alone |
| `/changepassword` | Change your own server account password |
| `/logout` | End your authenticated session and disconnect |
| `/privacy` | View the privacy policy and manage acceptance |
| `/lcx help` | List available commands |
| `/lcx info <name>` | Administrative account and session report |
| `/lcx alts <name>` | Report account links through shared IPs |
| `/lcx setpassword <name>` | Administrative server account password reset form |

Registration and login forms open automatically. `/lcx` is an alias of `/logincorex`.

**[All commands](docs/WIKI/EN/Commands.md) · [Permissions](docs/WIKI/EN/Permissions.md)**

## 📚 Documentation

**[English](docs/WIKI/EN/Home.md) · [Polski](docs/WIKI/Home.md)**

| Want to… | Open |
| --- | --- |
| Set up the plugin and learn daily operations | [Administrator guide](docs/WIKI/EN/ADMIN-GUIDE.md) |
| Help players sign in for the first time | [Player guide](docs/WIKI/EN/Player-guide.md) |
| Customize settings and appearance | [Configuration](docs/WIKI/EN/Configuration.md) · [Messages](docs/WIKI/EN/Messages.md) |
| Understand verified identity protection | [Account verification and UUID migration](docs/WIKI/EN/Premium.md) |
| Configure protection | [Server protection](docs/WIKI/EN/Server-protection.md) |
| Prepare a backup or update | [Database and backups](docs/WIKI/EN/Database.md) |
| Connect the plugin to other services | [Integrations](docs/WIKI/EN/Integrations.md) · [Velocity](docs/WIKI/EN/Velocity.md) |
| Solve a problem | [Help and FAQ](docs/WIKI/EN/Help.md) |

## 🛠️ For developers

The project separates domain logic, API, authentication, security, integrations, and storage into independent modules, with platform adapters for Paper and Velocity. Usage guides are available in [English](docs/WIKI/EN/Home.md) and [Polish](docs/WIKI/Home.md).

Build the Paper module:

```bash
./gradlew :logincorex-paper:build
```

Run the full build, tests, and JAR content verification:

```bash
./gradlew clean buildAll
```

Distributions are written to `logincorex-paper/build/libs` and `logincorex-velocity/build/libs`. See the [installation guide](docs/WIKI/EN/Installation.md) for selecting your Minecraft variant.

## 💬 Support and development

Have an idea or a problem? [Open an issue](https://github.com/SyntaxDevTeam/LoginCoreX/issues) with your plugin, server, and Java versions, plus steps to reproduce the problem. Remove passwords, secrets, API keys, and player data before sharing logs.

## 📄 License

LoginCoreX is released under the [MIT License](LICENSE).

Created by [SyntaxDevTeam](https://github.com/SyntaxDevTeam).
