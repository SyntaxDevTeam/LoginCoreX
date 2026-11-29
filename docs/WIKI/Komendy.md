# Komendy

**Język / Language:** Polski · [English](EN/Commands.md)

[Home](Home.md) · [Uprawnienia](Uprawnienia.md) · [Poradnik gracza](Poradnik-gracza.md)

Poniższe komendy działają na serwerze gry. Używa się ich po zalogowaniu, bezpośrednio w Minecraft. Konsola obsługuje pomoc, raporty, reload i komendy migracji; nie otworzy okna do wpisania hasła.

| Komenda | Dla kogo | Co robi |
| --- | --- | --- |
| `/premium` | Gracz | Włącza logowanie premium po zalogowaniu lub otwiera ponownie przygotowany formularz migracji po weryfikacji Mojang |
| `/unregister` | Zalogowane konto offline z lokalną bazą SQLite | Otwiera formularz potwierdzenia trwałego wyrejestrowania |
| `/changepassword` | Zalogowany gracz | Otwiera okno zmiany własnego hasła |
| `/logout` | Zalogowany gracz | Kończy sesję i rozłącza gracza |
| `/lcx`, `/lcx help` | Zalogowany gracz lub konsola | Pokazuje sformatowaną listę komend dostępnych dla bieżącego nadawcy |
| `/lcx reload` | Zalogowany administrator lub konsola | Przeładowuje ustawienia obsługiwane w runtime, obecnie listę pomijanych katalogów migracji |
| `/lcx info <nick>` | Zalogowany administrator lub konsola | Pokazuje raport konta, sesji, bezpieczeństwa i danych dostępnych dla uprawnień administratora |
| `/lcx alts <nick>` | Zalogowany administrator lub konsola | Pokazuje powiązania kont przez historię wspólnych adresów |
| `/lcx setpassword <nick>` | Administrator z odpowiednim uprawnieniem | Otwiera okno ustawienia nowego hasła konta gracza |
| `/lcx migrate status <nick>` | Administrator lub konsola | Pokazuje ostatni trwały ticket migracji UUID |
| `/lcx migrate inspect <nick> [stare-uuid]` | Administrator lub konsola | Sprawdza providery i potencjalne dane starego UUID bez wykonywania migracji |
| `/lcx migrate retry <nick>` | Administrator lub konsola | Ponawia istniejący `FAILED/PREPARED/MIGRATING` ticket przy użyciu tych samych backupów |
| `/lcx migrate recover <nick> [stare-uuid]` | Administrator lub konsola | Tworzy recovery dla konta już przełączonego przez starszą wersję LCX, wyłącznie po znalezieniu śladów starego UUID |

Komenda administracyjna `/logincorex` ma alias `/lcx`; podkomendy, argumenty i
uprawnienia są identyczne, np. `/lcx migrate status Alex`. Samo `/lcx` oraz
`/lcx help` wyświetla czytelną, kolorową listę komend. Lista jest filtrowana według
uprawnień nadawcy, więc zwykły gracz nie zobaczy komend administracyjnych, których nie
może wykonać. W grze pozycje listy są klikalne i wstawiają odpowiednią komendę do pola
czatu bez automatycznego jej wykonywania.

Dla `/logincorex alts <nick>` (także `/lcx alts <nick>`) klient Minecraft
podpowiada nazwy aktualnie połączonych graczy podczas wpisywania argumentu. Podpowiedzi
są tylko ułatwieniem — nadal można ręcznie podać nazwę gracza offline. Lista jest
udostępniana konsoli albo zalogowanemu graczowi; sama gałąź `alts` nadal wymaga
`logincorex.admin.alts`, a sesja PRE_AUTH nie otrzymuje tych nazw.

`<nick>` zastąp nazwą gracza, bez nawiasów. Przykład: `/logincorex setpassword Alex`.

## Raport konta `info`

Podstawowy raport pokazuje nick, ID konta LoginCoreX, Minecraft UUID, typ i stan konta,
daty, aktywną sesję, sposób logowania oraz aktualny wynik sprawdzenia nicku Mojang.
Nick bez konta w bazie nadal może otrzymać wynik weryfikacji tożsamości Minecraft.

Dodatkowe uprawnienia dodają historię IP, GeoIP i reputację sieci, stan blokady, licznik
błędnych logowań, najwyżej 10 najnowszych zdarzeń audytu oraz powiązane konta. Pełna
historia audytu pozostaje w bazie. Konsola widzi wszystkie sekcje. Hashe haseł i sekrety
nigdy nie są pokazywane.

Dialog rozdziela długie identyfikatory do osobnych wierszy, używa węższej kolumny oraz
skraca znaczniki czasu do sekund w UTC, aby dane nie wychodziły poza ekran przy typowej
skali interfejsu Minecrafta. Konsola nadal otrzymuje ten sam raport tekstowy.

## Ustawienie hasła przez administratora

Najpierw upewnij się, że pomagasz właścicielowi konta. Zaloguj się na serwerze, wpisz komendę z nickiem, a nowe hasło podaj w otwartym oknie. Operacja zostaje zapisana w historii zdarzeń. Jeśli wskazany gracz jest online, zostanie rozłączony i będzie musiał zalogować się nowym hasłem.

Przekaż nowe hasło prywatnie i poproś gracza o zmianę przez `/changepassword`. Ta komenda nie zmienia hasła konta Microsoft.

## A gdzie `/login` i `/register`?

Logowanie i rejestracja otwierają się automatycznie w oknie. `/login` i `/register` bez argumentów ponownie otwierają odpowiednie, już przygotowane okno podczas PRE_AUTH po wejściu do gry. Nie wpisuj hasła w komendzie. Komenda nie zmienia rodzaju formularza: `/register` nie zastępuje logowania do istniejącego konta. Podczas wysyłania formularza ponowne otwarcie jest pomijane. W autoryzacji przed wejściem do gry (Configuration Phase) korzystaj z automatycznego okna; komendy gracza nie są wtedy dostępne. Przed zalogowaniem `/premium` może dodatkowo otworzyć przygotowany [formularz migracji](Premium.md).

`/logincorex reload` przeładowuje obecnie
`migration.unmanaged-plugin-scan.ignored-plugin-directories` bez restartu i bez zatrzymywania
uwierzytelniania. Pozostałe ustawienia nadal wymagają pełnego restartu serwera; komenda
potwierdza liczbę aktywnych pominięć albo zachowuje poprzednią listę przy błędnym YAML/nazwie.

`lcx diagnose <nick>` działa w konsoli Paper. Pokazuje tryb logowania,
wynik sprawdzania profilu i stan połączenia z serwerem sesji Mojang.
[Interpretacja wyniku](Pomoc.md#nie-można-bezpiecznie-zweryfikować-statusu-nicku)

## Wyrejestrowanie konta offline

Wpisz `/unregister` bez argumentów, podaj bieżące hasło serwerowe w oknie i wybierz
**Wyrejestruj konto**. Po powodzeniu wtyczka usuwa hasło i zapis zgody, a połączenie
zostaje zamknięte. Nick i UUID pozostają zarezerwowane. Dane świata i innych wtyczek
oraz audyt administratora są nadal przechowywane. Niedomknięta migracja blokuje operację.

Komenda działa dla kont offline na backendzie z własną bazą SQLite, także gdy
gracze wchodzą przez Velocity.

## Podejrzane multi-konta

`/logincorex alts Alex` pokazuje konta używające wspólnych adresów z Alexem
w dostępnej historii ostatnich 30 dni oraz liczbę wspólnych adresów. Wymaga
`logincorex.admin.alts`. Wynik zawiera maksymalnie 20 kont i informuje o obcięciu.
Szczegóły i ograniczenia opisuje [Ochrona serwera](Ochrona-serwera.md).

## VPN i multi-konta na proxy

Velocity ma własne ustawienia w `logincorex.yml`: `storage.enabled` włącza odczyt
wspólnej bazy Paper, `multi-account.action` wybiera `ALERT`, `DENY` lub `DISABLED`.
`ip-intelligence.enabled` włącza VPN/proxy/Tor (domyślna akcja `DENY`);
`show-geo` dodaje kraj i ASN. Kontrole odrzucają połączenie przed serwerem gry.
Obie integracje są domyślnie wyłączone; brak wspólnej historii nie wykryje zmiany IP.

`alerts.enabled`, `alerts.console` i `alerts.cooldown-seconds` sterują powiadomieniami
proxy. Alert dotyczy próby wejścia pod nickiem, nie potwierdzonego logowania hasłem.
Nadaj na proxy `logincorex.admin.alerts` oraz `logincorex.admin.alts` dla raportu
`/logincorex alts <nick>`. Pozostałe podkomendy trafiają do Paper.
Administrator z lokalnie przypisanym UUID wymaga poprawnego zalogowania na backendzie i wspólnego,
osobnego `staff-proof.secret` (co najmniej 32 bajty) na Paper i proxy.
Konsola i administrator uwierzytelniony przez Mojang nie potrzebują tego sekretu.

Pełne ustawienia, zachowanie przy awarii i kolejność wdrożenia:
[Konfiguracja Velocity](Velocity.md). Opcje alertów opisane
powyżej dla Paper pozostają lokalne; można je wyłączyć, aby nie dublować powiadomień.


## Migracja UUID po weryfikacji tożsamości

Dla nowych przypadków migracja uruchamia się automatycznie po poprawnej weryfikacji Mojang
i podaniu poprzedniego hasła serwerowego. Gracz jest rozłączany przed kopiowaniem danych.

Komendy `migrate` służą przede wszystkim administracji:

- `status` — odczyt trwałego ticketu: typ `UPGRADE/RECOVERY`, stan, source/target UUID i ostatni błąd,
- `inspect` — diagnostyka providerów bez zapisu; opcjonalne UUID pomaga, gdy historyczna wielkość liter nicku zmieniła standardowe offline UUID,
- `retry` — ponawia ten sam ticket; nie tworzy nowej migracji i nie usuwa backupów,
- `recover` — naprawia konto już zmigrowane przez starą wersję LoginCoreX.

`recover` nie ufa samemu nickowi. LoginCoreX musi znaleźć rzeczywisty ślad danych pod
starym UUID w kontrolowanym providerze lub w skanerze niezarządzanych katalogów. Jeżeli
nie ma dowodu danych, recovery nie zostanie utworzone.

Docelowe konto musi być offline podczas `retry` i `recover`. Niedokończone recovery
blokuje logowanie premium do czasu bezpiecznego zakończenia albo skutecznego rollbacku.


### Prywatność

`/privacy` lub `/privacy show` pokazuje zasady po uwierzytelnieniu. /privacy accept zatwierdza; /privacy reject zapisuje odmowę i rozłącza; /privacy revoke wycofuje wcześniejszą akceptację i rozłącza; /privacy status odczytuje bieżący zapis. Uprawnienie: logincorex.command.privacy (domyślnie wszyscy gracze). W trakcie oczekiwania na zgodę dopuszczona jest tylko komenda /privacy.
