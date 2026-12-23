# Server protection

**Language / Język:** English · [Polski](../Ochrona-serwera.md)

[Home](Home.md) · [Configuration](Configuration.md) · [Integrations](Integrations.md)

LoginCoreX protects server access through authentication, account security and identity verification. Keep native Minecraft authentication enabled (`online-mode=true`) at the public entry point whenever possible. Where native authentication is not performed by the server (`online-mode=false`), LoginCoreX assumes responsibility for server-account authentication and access control, including official Minecraft session verification for protected usernames. Failed verification denies access. A server-account password is not proof of Minecraft ownership or a substitute for a valid game license.

**Current compatibility:** the standalone Paper module does not yet support native `online-mode=true`; it fails closed during initialization in that mode. Keep native authentication enabled if you do not need the plugin's managed authentication mode. For proxy deployments, distinguish the public entry point from the private backend; see the installation and Velocity guides. [Recommended use](Home.md#recommended-use)

## Authentication before gameplay

Before authentication, players cannot move normally, break/place blocks, use items, fight, chat, run commands or alter inventory. They are separated from authenticated players and protected from damage. Protection also covers buckets, books, vehicles, portals and other less obvious interactions. Test your own plugin combination on a private server.

Server passwords are stored as Argon2id hashes, not readable text. By default, five incorrect attempts lock the account for ten minutes; additional rate limits may reject attempts sooner.

## Bots and reconnect abuse

Connection guards apply before expensive database or external work. LoginCoreX observes connections, rapidly changing names, failed authentication and leaving before login. Suspicious behavior can quarantine an address.

By default, more than five distinct usernames from one IP within 30 seconds trigger ten minutes of quarantine. Behavior scoring adds another signal. Timeouts and pending-player limits prevent incomplete authentication from occupying unlimited capacity.

The default registration limit is three server registrations per IP. This is a persistent account limit; waiting or restarting does not reset it. Families, schools and carrier NAT may share an IP, so tune limits for your community one at a time.

## Recorded security information

Audit records include registrations, logins, denials, password changes and logout. They may contain names, account IDs and IPs, but not plaintext passwords. Restrict database and backup access. Application-level guards do not replace hosting protection against attacks saturating the network connection.

## Related-account reports

`/logincorex alts <name>` compares account address history, rather than trusting failed passwords or an unauthenticated attempt under someone else's name. The report does not automatically punish users or reveal raw addresses.

History keeps up to 16 distinct addresses per account; reports compare observations from the last 30 days and return at most 20 accounts. Expired observations are ignored and physically cleaned on a later write. History survives restarts and account UUID migration. These limits are independent of registration limits.

A shared address may mean one person, a household, carrier NAT or a VPN exit. A new name and completely new address with no shared history may go undetected. No matches do not prove that no alternate account exists.

## Automatic alerts and optional VPN/GeoIP

`multi-account.alerts.enabled: true` enables alerts following successful password authentication. Recipients must be authenticated and have `logincorex.admin.alerts`. Console delivery is controlled separately. Default per-account cooldown is 300 s; alerts show up to five related names, with the fuller report available through `alts`.

`ip-intelligence.enabled: true` enables optional proxycheck.io v3 checks. It is off by default. Public player IPs are sent over HTTPS; names, UUIDs and passwords are not. `LOGINCOREX_PROXYCHECK_API_KEY` overrides the YAML API key. An empty key uses the provider's anonymous quota.

`notify-on-vpn` permits VPN/proxy/Tor alerts without a related account. `show-geo` adds country and ASN to suspicious alerts; country, ASN or hosting alone does not trigger one. Network data describes an exit point, not a person's physical location. `?` means unavailable data; provider failure does not mean no VPN.

Checks have concurrency, cooldown, cache and request budgets. Overload may skip checks. Paper API timeouts do not block login or the local account report, and these alerts do not impose bans or country blocks. See [Configuration](Configuration.md).

### Where a result comes from

Paper and Velocity check an address in this order and stop at the first answer:

1. `exceptions.allow` (never VPN) and `exceptions.flag` (always VPN): single IPs or ranges such as `198.51.100.0/24`.
2. The Tor and VPN lists, downloaded in the background. They also work while proxycheck.io is down.
3. A remembered earlier result.
4. proxycheck.io. An address missing from the lists is checked here, never assumed clean.

Alerts name the source. List results have no country, ASN or risk level. In a customized language file, add `<source>` to `risk_alert.network` (Paper) or `risk.network_alert` (Velocity). Once a day and at shutdown the console shows how many answers each source gave, without addresses.

Your server downloads the lists from check.torproject.org and GitHub ([SyntaxDevTeam VPN list](https://github.com/SyntaxDevTeam/vpn-ip-list)); no player data is sent there. Report false alarms and missing VPNs in that repository. A damaged list, or one that suddenly loses more than half its entries, is refused and the previous copy stays. Disable a list with `lists.tor.enabled` or `lists.vpn.enabled`.

**Privacy:** `disk-cache: true` stores player IPs and results in `ip-cache.json`, without names or UUIDs. Entries are valid for at most 24 hours, but the file of a stopped server remains until its next start. Cover this in your privacy policy. `disk-cache: false`, or disabling `ip-intelligence`, deletes the file at startup.

## Proxy controls

Velocity separately supports shared-history and VPN/proxy/Tor checks before the backend, with `ALERT`, `DENY` or `DISABLED` policies where applicable. Both integrations are disabled by default. Proxy alerts concern connection attempts, not proof that the password was accepted. With `risk.failure-strategy: FAIL_CLOSED` (the default), an address that could not be checked is denied, even when the action is `ALERT`; this includes an exhausted proxycheck.io quota. Use `FAIL_OPEN` to admit such players. Staff with locally assigned identities require backend staff proof. See [Velocity](Velocity.md).

## Repeated “Took too long to log in”

Standalone Paper/Purpur/Folia tracks native LOGIN timeouts per IP. Defaults are `attempts: 3`, `window-seconds: 0` (attempts do not expire) and `ban-seconds: 86400` (24 hours). A positive window enables timed counting. Clients see remaining attempts; the third timeout produces a local “Suspicious connections.” block affecting everyone sharing that IP.

Counters and deadlines persist in `connection_timeout_state` in the configured database. Restarts preserve them; database backups include them. Read/write errors fail closed. The block belongs to LoginCoreX, not PunisherX or Minecraft's ban list. One Paper instance owns this table per database; do not share it between concurrently running Paper servers.

Incorrect passwords, PRE_AUTH timeouts and Mojang outages do not increment this counter. Velocity timeouts are not counted. Configuration changes require restart.
