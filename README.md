# CooldownView (Fabric 1.21.11)

Mod kliencki. Patrzysz na gracza, a w wybranym miejscu ekranu widzisz jego nick
i cooldowny itemów, których użył. Jeśli może użyć wszystkiego, nic się nie pokazuje.

## Użycie w grze
- `/cdhud` - otwiera ekran, na którym przeciągasz okienko myszką w dowolne miejsce.
- Config: `.minecraft/config/cooldownview.json`
  - `manual` - czasy wpisane ręcznie, np. `"blok widmo": 60` (sekundy, nazwa itemu małymi literami).
  - `learned` - mod uzupełnia to sam, gdy Ty użyjesz itemu i na ekranie pojawi się pasek
    w stylu "Blok widmo 38s".
  - `maxDistance` - jak daleko patrzy (domyślnie 64 bloki).

## Jak to działa
Serwer wysyła cooldowny tylko ich właścicielowi, więc mod sam wykrywa użycie itemu przez
innego gracza (zamach ręką, jedzenie/picie) i odlicza czas, który zna z configu albo
z Twoich własnych pasków. Gdy czasu nie zna, pokazuje szary napis "12s temu".

## Budowanie (GitHub Actions)
1. Załóż repozytorium na github.com, wrzuć wszystkie pliki z tego folderu (razem z `.github`).
2. Zakładka **Actions** -> **build** -> kliknij ostatni przebieg -> na dole **Artifacts**
   -> `cooldownview-mod` (zip z plikiem .jar).
3. Plik .jar wrzuć do `.minecraft/mods` (potrzebny Fabric Loader i Fabric API dla 1.21.11).
