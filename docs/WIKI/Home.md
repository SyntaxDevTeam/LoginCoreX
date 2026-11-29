# LoginCoreX

**Język / Language:** Polski · [English](EN/Home.md)

## Twoje konto. Twój nick. Twoja gra.

LoginCoreX to plugin do logowania na serwerach Minecraft Java Edition. Pomaga chronić konta graczy i pilnuje, żeby osoba, która jeszcze się nie zalogowała, nie mogła grzebać w skrzynkach, niszczyć budowli ani przeszkadzać innym.

## Zalecane użycie

LoginCoreX chroni dostęp do serwera poprzez uwierzytelnianie, zabezpieczenie kont i weryfikację tożsamości. Na publicznym punkcie wejścia zalecamy zachowanie natywnego uwierzytelniania Minecraft (`online-mode=true`), gdy jest to możliwe. Gdy serwer nie wykonuje natywnego uwierzytelniania (`online-mode=false`), LoginCoreX przejmuje odpowiedzialność za uwierzytelnianie kont serwerowych i kontrolę dostępu, w tym oficjalną weryfikację sesji Minecraft dla chronionych nicków. Nieudana weryfikacja kończy połączenie. Hasło serwerowe nie potwierdza posiadania gry i nie zastępuje ważnej licencji Minecraft.

**Aktualna zgodność:** moduł Paper na samodzielnym serwerze nie obsługuje jeszcze natywnego `online-mode=true`; w tym trybie inicjalizacja kończy się blokadą dostępu (fail-closed). Jeśli nie potrzebujesz trybu uwierzytelniania zarządzanego przez plugin, zachowaj natywne uwierzytelnianie. W sieci proxy rozróżnij publiczne wejście i prywatny backend; zobacz instrukcje instalacji i Velocity.

Nie popieramy piractwa. Zachęcamy do korzystania z legalnej kopii gry i zakupu Minecraft: Java Edition w oficjalnym sklepie. [Minecraft.net](https://www.minecraft.net/en-us/store/minecraft-java-bedrock-edition-pc)

## Co zyskujesz?

- **Rejestracja i logowanie do konta serwerowego.** Gracz wpisuje hasło w oknie Minecrafta. Nie musi pamiętać komendy ani wpisywać hasła na czacie.
- **Ochronę nicków graczy premium przed podszywaniem się.** Samo wpisanie cudzego nicku w launcherze nie daje dostępu do konta. Właściciel chronionego nicku musi pomyślnie przejść oficjalną weryfikację sesji Minecraft.
- **Spokojniejszy start gry.** Przed zalogowaniem gracz jest oddzielony od normalnej rozgrywki.
- **Mniej nadużyć.** Plugin ogranicza masowe połączenia, zgadywanie haseł i tworzenie wielu kont.
- **Własny styl.** Możesz zmienić teksty, kolory i ustawienia, żeby pasowały do Twojego serwera.
- **Prosty początek.** Domyślna baza zapisuje konta w pliku — nie musisz od razu zakładać osobnej bazy danych.

## Zacznij tutaj

Chcesz wypróbować LoginCoreX? Przejdź do [pobierania i instalacji](Instalacja.md), przygotuj serwer testowy i sprawdź pierwsze logowanie.

Wolisz przejść przez całą konfigurację krok po kroku? Otwórz [przewodnik administratora](ADMIN-GUIDE.md). Wymagania środowiska znajdziesz na stronie [zgodności](Zgodnosc.md).

## Wybierz temat

| Strona | Co znajdziesz |
| --- | --- |
| [Przewodnik administratora](ADMIN-GUIDE.md) | Od pierwszego startu do codziennej obsługi |
| [Instalacja](Instalacja.md) | Plik pluginu, wymagania i pierwsze uruchomienie |
| [Możliwości pluginu](Mozliwosci.md) | Pełny przegląd funkcji i obecnych ograniczeń |
| [Poradnik gracza](Poradnik-gracza.md) | Rejestracja, logowanie i zmiana hasła |
| [Komendy](Komendy.md) | Wszystkie dostępne komendy |
| [Uprawnienia](Uprawnienia.md) | Dostęp dla graczy i administracji |
| [Konfiguracja](Konfiguracja.md) | Pełna lista ustawień Paper |
| [Tożsamość konta](Premium.md) | Weryfikacja tożsamości i zarządzanie UUID |
| [Ochrona serwera](Ochrona-serwera.md) | Hasła, boty, limity i blokady |
| [Wiadomości](Wiadomosci.md) | Własne teksty, kolory i okna |
| [Baza danych i kopie](Baza-danych.md) | Zapis kont, aktualizacje i przywracanie |
| [Integracje](Integracje.md) | CleanerX i PunisherX |
| [Velocity](Velocity.md) | Połączenie proxy z serwerem gry |
| [Pomoc i FAQ](Pomoc.md) | Rozwiązania najczęstszych problemów |
| [Zgodność](Zgodnosc.md) | Platformy i granice obecnej wersji |
