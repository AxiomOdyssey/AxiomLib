# AxiomLib

Базовая библиотека сборки **Axiom Odyssey** для Minecraft **1.7.10** (Forge).

От неё зависят собственные контент-моды Axiom Odyssey. Содержит общие утилиты,
регистрацию блоков/предметов, конфиг и Mixin-фундамент (здесь же со временем —
собственные багфиксы).

## Характеристики
- **Minecraft:** 1.7.10
- **Forge:** 10.13.4.1614
- **Java для сборки:** 17+ (проект собирается и на Java 21–25)
- **modid:** `axiomlib`
- **package:** `com.axiomodyssey.axiomlib`

## Сборка
```bash
./gradlew build
```
Готовый jar появится в `build/libs/`. Его нужно положить в папку `mods/` сборки
Axiom Odyssey.

## Зависимости среды выполнения
Запуск 1.7.10 на Java 17+ обеспечивают **lwjgl3ify** и **UniMixins**
(разработка [GTNewHorizons](https://github.com/GTNewHorizons)). AxiomLib
использует их как внешние зависимости и **не** включает их код в себя.

## Инструмент сборки
Проект использует [RetroFuturaGradle](https://github.com/GTNewHorizons/RetroFuturaGradle)
— плагин Gradle для разработки модов 1.7.10 на современном JDK. Это инструмент
разработки, он не входит в поставляемый jar.

## Лицензия
См. [LICENSE](LICENSE).
