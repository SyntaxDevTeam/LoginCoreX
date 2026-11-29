# LoginCoreX

**Language / Język:** English · [Polski](../Home.md)

## Your account. Your name. Your game.

LoginCoreX protects access to Minecraft Java Edition servers with in-game authentication, account protection and connection abuse controls.

## Recommended use

LoginCoreX protects server access through authentication, account security and identity verification. Keep native Minecraft authentication enabled (`online-mode=true`) at the public entry point whenever possible. Where native authentication is not performed by the server (`online-mode=false`), LoginCoreX assumes responsibility for server-account authentication and access control, including official Minecraft session verification for protected usernames. Failed verification denies access. A server-account password is not proof of Minecraft ownership or a substitute for a valid game license.

**Current compatibility:** the standalone Paper module does not yet support native `online-mode=true`; it fails closed during initialization in that mode. Keep native authentication enabled if you do not need the plugin's managed authentication mode. For proxy deployments, distinguish the public entry point from the private backend; see the installation and Velocity guides.

We do not support piracy. Use a licensed copy of Minecraft: Java Edition and buy the game from the official store. [Minecraft.net](https://www.minecraft.net/en-us/store/minecraft-java-bedrock-edition-pc)

Whether you run a server for friends or a growing community, start with a local SQLite database, customize your messages and manage authentication in one place.

## What do you get?

- **Server-account registration and sign-in:** create an account and enter a password in a Minecraft dialog without typing it into chat or a command.
- **Premium username impersonation protection:** choosing someone else's protected name in a launcher does not grant access to their account. Ownership must be confirmed through official Minecraft session verification.
- **Protected gameplay:** players waiting for authentication cannot interact with the world.
- **Abuse controls:** limits on connections, password attempts, registrations and reconnects.
- **Your server's style:** customizable text, colors and dialog labels.
- **A simple start:** the default database stores accounts locally without a separate database server.

## Get started

Follow [Download and installation](Installation.md), or use the [Administrator guide](ADMIN-GUIDE.md) for a complete setup walkthrough. See [Compatibility](Compatibility.md) for environment requirements.

| Guide | What it covers |
| --- | --- |
| [Administrator guide](ADMIN-GUIDE.md) | Initial setup and daily operations |
| [Installation](Installation.md) | Downloads, requirements and first launch |
| [Features](Features.md) | Available functionality |
| [Player guide](Player-guide.md) | Registration, login and passwords |
| [Commands](Commands.md) | Player and administrative commands |
| [Permissions](Permissions.md) | Access for players and staff |
| [Configuration](Configuration.md) | Paper settings and defaults |
| [Account identities](Premium.md) | Verification and UUID migration |
| [Server protection](Server-protection.md) | Passwords, bots, limits and quarantine |
| [Messages](Messages.md) | Text, colors and privacy dialogs |
| [Database and backups](Database.md) | Storage, updates and recovery |
| [Integrations](Integrations.md) | CleanerX, PunisherX and migration adapters |
| [Velocity](Velocity.md) | Proxy setup and backend protection |
| [Help and FAQ](Help.md) | Troubleshooting |
| [Compatibility](Compatibility.md) | Platforms and requirements |
