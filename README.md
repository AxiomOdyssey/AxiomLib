<div align="center">

<img src="banner.svg" alt="Axiom Odyssey" width="880">

# AxiomLib

**Базовая библиотека сборки Axiom Odyssey для Minecraft 1.7.10 (Forge).**

[![License](https://img.shields.io/badge/License-LGPL_v3.0-7C5CFF?style=flat-square)](LICENSE)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.7.10-43D6C4?style=flat-square)](https://www.minecraft.net/)
[![Java](https://img.shields.io/badge/Java-21–25-B7AEE8?style=flat-square)](https://adoptium.net/)

</div>

---

От неё зависят собственные контент-моды **Axiom Odyssey**. Содержит общие утилиты,
регистрацию блоков/предметов, конфиг и Mixin-фундамент, а также элементы интерфейса
(например, современный экран выбора миров в стиле новых версий).

## Характеристики
- **Minecraft:** 1.7.10 · **Forge:** 10.13.4.1614
- **Java для сборки:** 17+ (собирается и на Java 21–25)
- **modid:** `axiomlib` · **package:** `com.axiomodyssey.axiomlib`

## Возможности
- **Экран выбора миров** в стиле новых версий: поиск, превью миров (снимок кадра),
  кликабельный путь к папке, переименование/удаление/создание.

## Сборка
```bash
./gradlew build
```
Готовый jar появится в `build/libs/` — положить в папку `mods/` сборки Axiom Odyssey.

## Среда выполнения
Запуск 1.7.10 на современной Java обеспечивают
[lwjgl3ify](https://github.com/AxiomOdyssey/lwjgl3ify) и
[UniMixins](https://github.com/AxiomOdyssey/UniMixins) — AxiomLib использует их как
внешние зависимости и **не** включает их код в себя.

## Лицензия
Распространяется под **GNU LGPL v3.0** — см. [LICENSE](LICENSE).
