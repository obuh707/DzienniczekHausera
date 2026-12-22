# Dzienniczek stanów on-off – aplikacja na Androida

[![Build APK](https://github.com/obuh707/DzienniczekHausera/actions/workflows/build.yml/badge.svg)](https://github.com/obuh707/DzienniczekHausera/actions/workflows/build.yml)

Elektroniczna wersja dzienniczka Hausera dla osób z chorobą Parkinsona: wpis stanu co 30 minut, z informacją o pompie z lekiem (np. Produodopa).

## Gotowe APK

Każdy push na `main` buduje aplikacje w GitHub Actions i publikuje je w wydaniu **[Najnowsza wersja](https://github.com/obuh707/DzienniczekHausera/releases/latest)**: `DzienniczekHausera-telefon.apk` i `DzienniczekHausera-zegarek.apk`.

Wersje debug są podpisane wspólnym kluczem z folderu `keystore/` (tylko do użytku własnego), więc kolejne wersje z CI i z Android Studio instalują się jedna na drugiej, a telefon i zegarek się „widzą”.

## Jak uruchomić

1. Android Studio (Ladybug lub nowsze) → **File › Open** → wybierz ten folder.
2. Poczekaj na synchronizację Gradle. Jeśli Studio zaproponuje aktualizację wersji (AGP, Kotlin, biblioteki), możesz się zgodzić.
3. Uruchom na telefonie lub emulatorze z Androidem 9 (API 28) lub nowszym.
4. Testy jednostkowe: prawy klik na `app/src/test` → **Run Tests**, albo `./gradlew test`.

## Co już jest

- **Ekran „Dziś”**: pięć stanów Hausera dla bieżącego pola 30-minutowego, oś doby (48 pól). Dotknięcie wcześniejszego pola pozwala je poprawić.
- **Pompa**: ekran „Pompa z lekiem” (przycisk „Ustawienia pompy” lub „Używam pompy…”) – nazwa leku, prędkości trzech profili w ml/h (przecinek lub kropka, zaokrąglenie do 0,01 jak w pompie), objętość dawki dodatkowej. Na ekranie „Dziś”: Przełączanie profilu (niski / podstawowy / wysoki), zapis dawki dodatkowej. Każdy wpis stanu zapisuje się automatycznie z aktualnym profilem i prędkością w ml/h.
- **Przypomnienia** o każdej pełnej i wpół do godziny, z pytaniem o pole, które właśnie minęło. Przyciski **OFF / ON** zapisują stan bez otwierania aplikacji, **Inny…** otwiera aplikację na tym polu. Android pozwala na najwyżej 3 przyciski w powiadomieniu. Jeśli pole jest już wypełnione, przypomnienie się nie pokazuje. Cisza nocna: 23:00–7:00.
- **Raport** (na razie tylko obliczenia, bez ekranu): średnie godziny na dobę w każdym stanie, odsetek czasu OFF w czuwaniu, „dobry czas ON”, kompletność danych.
- **Baza Room**, wszystko lokalnie w telefonie (`allowBackup=false`).

## Moduły

| Moduł | Co to jest |
|---|---|
| `app` | aplikacja na telefon |
| `wear` | aplikacja na zegarek z Wear OS (np. Xiaomi Watch 2) – test obracania dłoni |
| `analysis` | czysty Kotlin: obliczenia testu, format przesyłu, norma osobista (wspólne dla obu) |

### Test obracania dłoni (zegarek)
1. W Android Studio wybierz konfigurację **wear** i jako urządzenie zegarek (debugowanie przez Wi-Fi: Ustawienia zegarka › Opcje programisty).
2. Na zegarku: aplikacja **„Test dłoni”** → Start → odliczanie 3-2-1 → wibracja → 10 s obracania → wibracja.
3. Zegarek liczy wynik od razu i wysyła surowe dane do telefonu. Telefon liczy wynik tym samym kodem i zapisuje go razem z surowymi danymi.
4. Na telefonie: **Testy ruchowe** → oznacz 3–5 testów z dobrego stanu ON jako **normę**. Kolejne wyniki pokażą się jako procent normy.

Telefon i zegarek muszą mieć **ten sam applicationId i ten sam klucz podpisu**. Przy instalacji z tego samego Android Studio (klucz debug) tak jest.

Liczone wskaźniki: tempo (obroty/s), zakres jednego ruchu (°), spadek zakresu między pierwszymi a ostatnimi 3 s, regularność rytmu, zatrzymania > 0,25 s. Oś obrotu wyznaczana jest automatycznie, więc nie ma znaczenia, na której ręce i jak założony jest zegarek.

### Wstań i idź (zegarek)
Na zegarku: menu › **Wstań i idź**. Usiądź na krześle, Start → po wibracji wstań, przejdź 3 m, zawróć, wróć, usiądź i dotknij ekranu (**STOP**). Wynik: czas całkowity (dokładny) oraz szacowane z czujników: czas wstawania i siadania, kroki, kadencja, liczba i czas obrotów, wymach ręki z zegarkiem. Limit 45 s.

### Równowaga (zegarek)
Na zegarku: menu › **Równowaga**. Stań przy ścianie lub krześle (najlepiej przy drugiej osobie), stopy razem, dłoń z zegarkiem na mostku. 30 s z oczami otwartymi → podwójna wibracja = zamknij oczy → 30 s z zamkniętymi → długa wibracja = koniec. Przycisk ✕ przerywa test w każdej chwili. Wynik: kołysanie (mm/s²) w obu częściach, stosunek zamknięte/otwarte, ruchy korekcyjne.

W menu zegarka ustawiasz też, na której ręce go nosisz – trafia to do wyników (wymach ręki).

### Stukanie palcem (telefon)
Testy ruchowe › **Stukanie palcem**: wybór ręki, odliczanie, 10 s stukania na zmianę w dwa kółka (telefon płasko na stole). Wynik: tempo (poprawne stuknięcia/s), rytm, celność (dwa razy w to samo kółko albo obok = błąd), zmiana tempa między pierwszymi a ostatnimi 3 s, zatrzymania. Norma liczona osobno dla lewej i prawej ręki. Po teście można od razu zapisać stan (OFF/ON) w dzienniczku.

### Sen z zegarka (Health Connect)
1. W Mi Fitness: Profil › Dane zewnętrzne › **Health Connect** › zezwól na zapis snu.
2. W Dzienniczku: **„Pobieraj sen z zegarka”** → zgoda na odczyt snu.
3. Po każdym otwarciu aplikacji pojawi się propozycja, np. „Zegarek: sen 23:10–6:35 – wpisać 15 pól jako Sen?”. Pole liczy się jako sen, gdy sen (bez faz czuwania) zajmuje co najmniej 15 z 30 minut. Pola już wypełnione nie są nadpisywane.

### Pacjent i wkłucia
- **Imię i nazwisko pacjenta**: na górze ekranu „Dziś” (dotknij, aby wpisać lub zmienić). Trafia do nagłówka raportu i PDF.
- **Wkłucia pompy**: na karcie pompy przycisk **Wkłucia** – data, godzina i miejsce każdego wkłucia (gotowe miejsca albo własne), z uwagami. Karta pompy pokazuje ostatnie wkłucie i ile dni temu było. Wkłucia z wybranego okresu są w raporcie i PDF.

### Kroki i tętno z zegarka (Health Connect)
W raporcie przycisk **„Dodaj kroki i tętno z zegarka”** prosi o zgodę na odczyt kroków i tętna. Potem raport (dla okresów do 31 dni) pokazuje:
- szare słupki kroków pod każdym dniem karty Hausera (co 30 minut),
- średnią liczbę kroków na dobę i średnie tętno w czasie snu,
- średnio kroków na 30 minut i średnie tętno w każdym stanie (OFF, ON, ON z dyskinezami).
Dane są tylko czytane z Health Connect przy otwarciu raportu – aplikacja ich nie kopiuje do swojej bazy.

### Leki (poza pompą)
- **Lista leków**: karta „Leki” na ekranie „Dziś” › **Lista leków** – nazwa i typowa dawka (np. Madopar HBS 125 mg).
- **Przyjęcie**: dotknij leku na karcie „Leki”, potwierdź godzinę (domyślnie teraz) i dawkę. Działa też przy uzupełnianiu wcześniejszego dnia. Błędny wpis można usunąć.
- **Raport i PDF**: zielona kropka na karcie Hausera w polu, w którym przyjęto lek, oraz tabela „Leki przyjęte”.

### Ankieta objawów, zmiany i zdarzenia
- **Ankieta objawów** (raz w tygodniu, ok. 2 min): 24 objawy ruchowe i pozaruchowe (sen, nastrój, pamięć, zaparcia, pęcherz, zawroty, ból…), każdy na suwaku 0–100 za ostatnie 7 dni. Suwaki startują od poprzedniej ankiety. Ekran „Dziś” przypomina, gdy minął tydzień. To własna lista aplikacji – do porównywania pacjenta z nim samym, nie zwalidowana skala kliniczna.
- **Zmiany**: ostatnie 4 tygodnie wobec poprzednich 4 – czas OFF, ON z kłopotliwymi dyskinezami, testy ruchowe (% normy), wynik ankiety, upadki i zamrożenia. Przy wyraźnym pogorszeniu (progi celowo wysokie) ekran „Dziś” pokazuje „warto porozmawiać z lekarzem”. To podpowiedź, nie diagnoza.
- **Zdarzenia** jednym dotknięciem z godziną i opisem: upadek (U), zamrożenie chodu (Z), posiłek białkowy (P), skutek uboczny (S), inne (I). Na karcie Hausera jako kolorowe litery.
- W raporcie i PDF: tabela zmian, ankieta (objawy od najbardziej dokuczliwych, porównanie z poprzednią) i lista zdarzeń.

### Raport i PDF
**Raport** (3, 7, 30 dni albo dowolny zakres dat z kalendarza, do roku): czas OFF i ON z kłopotliwymi dyskinezami (godz./dobę i % czuwania), dobry czas ON, karta Hausera, liczba dawek dodatkowych i testów. **Zapisz PDF** tworzy kartę A4 w poziomie: kolory **i litery** (czytelne po druku czarno-białym), dawki dodatkowe, ustawienia i zmiany profilu pompy, tabela testów z % normy.

## Struktura

```
app/src/main/java/pl/hauser/dzienniczek/
├── DiaryApp.kt                 – start aplikacji, zależności
├── data/
│   ├── HauserState.kt          – 5 stanów
│   ├── Slots.kt                – podział doby na 48 pól, terminy przypomnień
│   ├── Entities.kt, DiaryDao.kt, AppDatabase.kt – Room
│   ├── PumpSettings.kt         – profile i prędkości pompy
│   ├── DiaryRepository.kt      – zapis stanu (z pompą), dawki dodatkowe
│   └── ReportCalculator.kt     – podsumowanie jak w papierowym dzienniczku
├── health/                     – Health Connect (sen), ekran wyjaśnienia zgody
├── report/                     – ekran raportu, PDF
├── reminders/                  – AlarmManager, powiadomienia, odbiorniki
├── wear/                       – odbiór wyników z zegarka
└── ui/                         – Compose: „Dziś”, pompa, testy, motyw
```

## Uwagi

- **Dokładne przypomnienia** na Androidzie 14+ wymagają zgody „Alarmy i przypomnienia” w ustawieniach aplikacji. Bez niej system może je przesunąć o kilka minut. Brakuje jeszcze ekranu, który o tę zgodę poprosi.
- **Prędkości profili** startują od przykładowych 0,28 / 0,32 / 0,36 ml/h – wpisz własne w ustawieniach pompy. Zakres 0,01–2,00 ml/h tylko wyłapuje literówki; to nie są limity medyczne.
- Aplikacja **niczego nie diagnozuje ani nie zaleca** – tylko zapisuje i podsumowuje.

## Następne kroki

1. Pozostałe ustawienia: tabletki (godziny dawek), cisza nocna, zgoda na dokładne alarmy, ręka z zegarkiem.
2. Przerwy w infuzji (odłączenie pompy).
3. Drżenie spoczynkowe na zegarku.
4. Pytanie o stan także po teście na zegarku.
