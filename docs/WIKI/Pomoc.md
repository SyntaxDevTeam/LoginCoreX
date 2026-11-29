# Pomoc i FAQ

**Język / Language:** Polski · [English](EN/Help.md)

[Home](Home.md) · [Poradnik gracza](Poradnik-gracza.md) · [Konfiguracja](Konfiguracja.md)

## Nie działa `/login` lub `/register`

To wydanie korzysta z automatycznego okna Minecrafta. Hasło wpisujesz w jego polu. Przed logowaniem komendy są zablokowane.

## Nie widzę okna logowania

Domyślnie każdy gracz korzysta z rejestracji i logowania hasłem. Gracz, który włączył `/premium`, loguje się przy kolejnych wejściach przez zweryfikowaną sesję Minecraft. Jeśli nie pojawia się formularz, administrator powinien sprawdzić wersję klienta, zgodność z serwerem, uruchomienie pluginu i błędy w konsoli. W pierwszej próbie użyj klienta zgodnego z wersją serwera, bez dodatków zmieniających ekran gry.

## Hasła nie są identyczne

Wpisz to samo hasło w oba pola. Sprawdź wielkie litery i przypadkowe spacje. Przy zmianie hasła obecne hasło ma osobne pole.

## Nieprawidłowe dane logowania

Sprawdź nick i hasło. Jeśli nie pamiętasz hasła, poproś administrację o pomoc. Nie zgaduj go wielokrotnie — możesz uruchomić czasową blokadę.

## Konto jest tymczasowo zablokowane

Domyślna blokada po błędnych hasłach trwa 10 minut. Odczekaj i spróbuj ponownie. Administrator może ustawić inny czas. Nie próbuj omijać blokady zmianą nicku lub adresu internetu.

## Zbyt wiele prób

Odczekaj przed następną próbą. Ochrona może reagować na szybkie wejścia, wychodzenie bez logowania lub wiele kont z jednego internetu. Jeśli problem dotyczy domowników, administrator powinien sprawdzić limity wspólnego IP.

## Nie mogę utworzyć kolejnego konta

Domyślny limit wynosi 3 rejestracje na IP. Ten limit jest trwały, więc samo czekanie go nie usuwa. Przyczyną odmowy może być też czasowy limit prób albo zajęty nick. Zgłoś problem administracji.

## Nie potwierdzono sesji Minecraft

Zamknij grę i zaloguj się w launcherze na konto Microsoft będące właścicielem nicku. Uruchom Minecrafta ponownie. Więcej na stronie [weryfikacji konta](Premium.md).

## Nie można sprawdzić statusu nicku

Usługi Minecrafta mogą być niedostępne albo serwer nie ma z nimi połączenia. Spróbuj później. Administrator powinien sprawdzić błędy połączenia i dostęp serwera do internetu. Wyłączenie ochrony nicków nie jest rozwiązaniem tej awarii.

## Serwer osiągnął limit trwających logowań

Poczekaj chwilę. Administrator powinien sprawdzić, czy nie trwa fala połączeń i czy logowanie nie utknęło przez problemy z bazą lub internetem. Samo zwiększenie limitu może powiększyć obciążenie.

## Uwierzytelnianie jest chwilowo niedostępne

Podczas uruchamiania serwer może jeszcze przygotowywać logowanie. Jeśli komunikat nie znika, administrator powinien sprawdzić pierwszy błąd LoginCoreX w konsoli, połączenie z bazą, pobieranie bibliotek i poprawność configu.

## Komenda zmiany hasła nic nie otwiera

Wykonaj ją w grze po zalogowaniu. Sprawdź [uprawnienia](Uprawnienia.md). Konsola nie obsłuży okna; zweryfikowane konto z pominięciem hasła musi najpierw ustawić hasło serwerowe, aby móc je później zmienić.

## Czy mogę przeładować plugin bez restartu?

`/lcx reload` przeładowuje wyłącznie listę pomijanych katalogów migracji. Pozostałe ustawienia i wiadomości wymagają pełnego restartu. Zachowanie PlugManX, w tym rozłączanie graczy i blokadę połączeń podczas wyłączenia, opisuje [Zgodność](Zgodnosc.md).

## Czy działa Bedrock, 2FA albo odzyskiwanie przez e-mail?

Te funkcje nie są dostępne w obecnym wydaniu. Geyser/Floodgate, 2FA i odzyskiwanie kont przez e-mail nie należą do gotowej obsługi.

## Jak zgłosić problem?

Podaj wersję LoginCoreX, wersję serwera i klienta, informację o Velocity oraz kroki prowadzące do błędu. Dołącz treść komunikatu i potrzebny fragment logu. Usuń hasła bazy, sekret Velocity, adresy IP i inne prywatne dane. Nie wysyłaj całej bazy graczy ani zdjęcia widocznego hasła.

## „Nie można bezpiecznie zweryfikować statusu nicku”

Po nieudanym wejściu wykonaj w **konsoli Paper** `lcx diagnose <nick>`.
Raport pokazuje stan pluginu, tryb standalone lub Velocity, wynik standardowego
lookupu profilu wraz z cache, dostępność HTTPS Discovery i `hasJoined` oraz ostatni
globalny kod diagnostyczny lookupu. Na Paper standalone pokazuje również liczniki
handshake od uruchomienia, także przy wyłączonym logowaniu śladu.
Odpowiedź `204` z `hasJoined` bez parametrów oznacza dostępność endpointu.
Liczniki `SESSION_REQUEST_TIMEOUT`, `PRE_LOGIN_TIMEOUT` i
`VERIFICATION_HANDOFF_TIMEOUT` wskazują etap przekroczenia limitu.

Przy błędach sprawdzania nicku szukaj w konsoli wpisów `[mojang-lookup]`.
Na samodzielnym Paper, Purpur i Folia niedostępność API profili pozwala
jeszcze zweryfikować sesję Minecraft na tym samym połączeniu.

| Przyczyna | Znaczenie |
| --- | --- |
| `HTTP_ERROR` | Usługa zwróciła błąd; `http_status=429` oznacza ograniczenie liczby zapytań |
| `DNS_ERROR` / `TLS_ERROR` / `TRANSPORT_ERROR` | Problem połączenia serwera z Minecraft Services |
| `QUEUE_TIMEOUT` | Upłynął czas oczekiwania na wolny wątek sprawdzania nicków |
| `HTTP_TIMEOUT` | Upłynął czas sprawdzania po rozpoczęciu żądania |
| `EXECUTOR_OVERLOADED` | Kolejka jest pełna lub executor został zatrzymany |
| `INVALID_RESPONSE` | Odpowiedź nie zawiera poprawnego identyfikatora profilu |
| `BACKOFF` | Trwa przerwa po wcześniejszym błędzie usługi |
| `INTERRUPTED` | Wątek żądania został przerwany, np. podczas zatrzymywania pluginu |
| `SECONDARY_RECOVERED` | Oficjalny zapasowy adres potwierdził profil premium |

`retry_after_seconds` wskazuje pozostały czas przerwy. Przy 429 plugin uwzględnia
`Retry-After` (sekundy lub data; maksymalnie 24 godziny), a przy braku poprawnej
wartości odczekuje 60 sekund. Po pozostałych błędach usługi/połączenia przerwa wynosi
2 sekundy, jeżeli zapasowy adres nie potwierdzi profilu. Próba na zapasowym
adresie mieści się w tym samym budżecie czasu i dotyczy tylko wybranych błędów
podstawowego adresu. Ważne wyniki z cache działają także podczas przerwy.

Każda kategoria ma limit jednej linii na 30 sekund. `suppressed` w kolejnej linii tej
kategorii podaje liczbę pominiętych powtórzeń. Wpisy nie zawierają danych graczy i nie
wymagają włączenia diagnostyki handshake. Przy niedostępnym lookupie standalone
wymaga poprawnej sesji Mojang. Jeżeli gracz widzi komunikat „Serwer nie mógł
dokończyć weryfikacji sesji Minecraft”, szukaj `SESSION_ERROR` lub `TIMEOUT`
w opcjonalnych wpisach `[premium-diag]`.

Angielskie wpisy Paper `Failed to verify username` / `invalid session` dotyczą
natywnego potwierdzenia sesji. Mogą pozostać angielskie w konsoli mimo polskiego
komunikatu wyświetlanego graczowi.
