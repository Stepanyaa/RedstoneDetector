# **🔴 RedstoneDetector 1.4.0** — Automatic Lag-Machine Defense for Minecraft ⚡🛡️

Find and stop redstone lag machines **before** your players start complaining about TPS. **RedstoneDetector** tracks activity and estimated server cost per chunk, classifies suspicious machine patterns, and can automatically suspend the chunks responsible for excessive load — while the rest of the server keeps running.

No more flying around the map and guessing which farm is hurting performance. RedstoneDetector shows the world, chunk coordinates, machine type, block activity, updates per second and estimated MSPT impact, then gives you tools to investigate and control the problem.

> 💡 **What's new in 1.4.0**
>
> - Event-based machine-topology analysis for hopper transfer cycles, flying-machine-like layouts, comparator loops, observer clocks and quasi-connectivity-like patterns.
> - More activity metrics, including crafters, sculk sensors, trapdoors, dispensers/droppers and item transport.
> - Optional protection and permissions integrations: WorldGuard, GriefPrevention, Lands and LuckPerms.
> - New diagnostics and administration tools: CoreProtect player analysis, Spark profiling, CSV reports, chunk labels, visual markers and hopper throttling.
> - SQLite chunk storage for Bukkit/Paper/Folia, with import from the previous YAML storage; historical metrics are also recorded in CSV.
> - Grouped freeze notifications, nearby-player information and a queued Discord webhook sender that respects rate limits.

[![Discord](https://img.shields.io/badge/Discord-Join-blue?logo=discord&logoColor=white)](https://discord.gg/PXDzCQZUch)
[![YouTube](https://img.shields.io/badge/YouTube-Subscribe-red?logo=youtube&logoColor=white)](https://www.youtube.com/@Stepanyaa)
[![GitHub](https://img.shields.io/badge/GitHub-Repo-yellow?logo=github&logoColor=white)](https://github.com/Stepanyaa/RedstoneDetector)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-1bd96a?logo=modrinth&logoColor=white)](https://modrinth.com/project/redstonedetector)
[![FastStats](https://img.shields.io/badge/FastStats-Metrics-orange)](https://faststats.dev/project/redstonedetector)

*Scroll down for the Russian version / Прокрутите вниз для русской версии* 🇷🇺

---

## 🚀 **Why RedstoneDetector?**

- 🔍 **Chunk cost analysis** — ranks chunks using activity counters and estimated MSPT impact, not only block counts
- 🧊 **Actual mechanism suspension** — suspends supported redstone mechanisms instead of merely cancelling a visual alert or hiding the symptoms
- 🤖 **Automatic lag-machine protection** — can freeze chunks that remain excessively active or contribute to low TPS, then release them automatically
- 🧠 **Machine-pattern recognition** — identifies common event-observed patterns such as hopper cycles, observer clocks, comparator loops and flying-machine-like layouts
- 🐛 **Dedicated sculk detector** — tracks excessive activations, vibration loops, synchronized groups and repeat bursts
- 🚪 **Dedicated trapdoor detector** — tracks rapid toggling, clusters and redstone-driven activity bursts
- 🌐 **Global freeze** — stop or resume redstone activity across the server
- 📊 **Live dashboard** — status and chunk data refresh automatically without repeatedly reopening the menu
- 🧾 **Freeze history** — review recent automatic and manual chunk freezes
- 🛡️ **Protection integrations** — use supported claim data to identify owners and optionally protect non-foreign farms from automatic freezing
- 🔬 **Admin diagnostics** — CoreProtect analysis, Spark profiles, CSV reports, chunk labels and visual markers
- 🌍 **13 built-in languages** — with per-player client-language detection
- 🧩 **Multiple platforms** — Bukkit/Spigot/Paper/Purpur/Mohist/Arclight/Folia and Sponge

> Machine classification is event-driven and heuristic. It uses observed activity and topology data; it is not a full scan or a complete simulation of Minecraft's internal redstone update engine.

---

## 🧊 **Freeze system**

### 🤖 Automatic stop

- A chunk can be frozen when the server is under load and the chunk remains expensive for several seconds.
- Extremely active chunks can be frozen independently of the TPS threshold (`auto-freeze-updates-per-second`, default `800`).
- Sculk and trapdoor detectors can trigger a freeze for the detected chunk or a configurable radius around it.
- Frozen chunks are released automatically after `auto-unfreeze-seconds` (default `60`) so they can be evaluated again.
- Suspension and restoration are budgeted per tick to reduce the chance of a large freeze operation causing another tick spike.
- Sculk sensors, calibrated sensors and shriekers are restored to a clean state when a freeze is released.

### 🌐 Global freeze

- Stops redstone activity across every world.
- Detection and ranking continue while the server is under load.
- The operation is reversible: resume restores suspended mechanisms.

### ✋ Manual control

- Freeze or unfreeze redstone globally.
- Use the GUI or commands to inspect and manage chunks.
- Apply hopper throttling to limit item-transfer events in a selected chunk.
- Remove redstone blocks with a restore option where supported.
- Remove non-player entities from a chunk.
- Forget a chunk so it stops being tracked.

---

## 📊 **Live dashboard & GUI**

- **Server status** — TPS, MSPT, suspicious chunks, frozen chunks, global-freeze state and last scan
- **Activity per second** — redstone, pistons, hoppers, observers, comparators, sculk sensors, trapdoors, crafters, dispensers/droppers, scheduled updates, entities and block entities
- **Active detections** — active freezes, sculk/trapdoor watches and suspended chunks
- **Chunk ranking** — sort by estimated server cost, updates per second, mechanisms or entities
- **Chunk details** — world, coordinates, component counts, activity, estimated impact, detector name, machine type and suspended blocks
- **Quick actions** — inspect, teleport, freeze/unfreeze, stop/resume, remove redstone, remove entities and forget a chunk
- **Automatic refresh** — the open screen updates without recreating the inventory, so the cursor does not jump
- **Freeze history** — inspect recent freeze events and their recorded details

Recognized patterns include flying-machine-like layouts, observer clocks, piston clocks, redstone clocks, rapid-update machines, infinite update loops, hopper/item-transport cycles, comparator loops and quasi-connectivity-like patterns. Dedicated sculk and trapdoor detectors are also included.

---

## 🛡️ **Integrations & diagnostics**

- **WorldGuard** — display region owners and optionally exclude configured owners or protected areas from automatic freezing.
- **GriefPrevention and Lands** — optional owner lookup on Bukkit-based servers.
- **Sponge claim APIs** — best-effort lookup for compatible Sponge plugins that expose a location-based API; Bukkit hooks do not automatically work on Sponge.
- **LuckPerms** — configure automatic-freeze thresholds by primary group, with world-context lookup when available.
- **CoreProtect** — `/rd analyze <player>` queries player activity in tracked chunks over the previous 30 days on Bukkit-based servers. The result is grouped by world and chunk.
- **Sponge player history** — `/rd analyze <player>` uses session activity collected by RedstoneDetector (up to 24 hours); it is not a CoreProtect archive.
- **Spark** — `/rd profile` starts a server-wide Spark profile and annotates it with the selected chunk and RedstoneDetector's internal estimate. Spark does not provide a verified MSPT breakdown for an individual chunk.
- **CSV and Discord reports** — `/rd report [hours]` exports the top 10 chunks to `reports/` and sends a short Discord report when the webhook is enabled.
- **Chunk labels and markers** — `/rd mark` stores a chunk label; `/rd hologram` displays a visual marker where the platform API supports it.

These integrations are optional. RedstoneDetector can run without CoreProtect, Spark, LuckPerms or a claim-protection plugin. Claim lookups depend on the APIs exposed by the installed plugin and its version.

---

## 🔔 **Notifications**

- Personal chat alerts are opt-in and can be controlled with `/rd notify <on|off>`.
- Administrators can be prompted to enable chat alerts when they join; the prompt can be configured.
- A machine affecting multiple chunks is reported as a grouped event instead of flooding chat or the console with one line per chunk.
- Freeze notifications can include players found within a configurable radius of the affected machine (default `64` blocks). Nearby presence is informational and does not prove who built or activated a machine.
- Discord notifications use a queue, a minimum interval between requests and retry handling for HTTP 429 rate limits.
- Discord webhook delivery is disabled until a webhook URL is configured and notifications are enabled.

---

## 💾 **Storage & performance**

- **Bukkit/Paper/Folia chunk data** — SQLite storage, with automatic import from an existing `chunk-data.yml` when the database is empty. YAML is kept as a backup; a YAML fallback is available if the SQLite driver cannot be used.
- **Sponge storage** — retains its platform-specific storage backend.
- **Metric history** — minute-based samples are written to `chunk-metrics.csv`; retention is configurable through `reports.history-retention-days` (`0` disables cleanup).
- **Background lookups** — CoreProtect player and chunk lookups use a separate daemon executor to reduce work on the server thread.
- **Budgeted work** — chunk scanning and freeze/restore operations are split across ticks to limit spikes.

---

## ⚡ **Platform & version support**

| Platform | Status |
| --- | --- |
| Bukkit / Spigot | ✅ Supported |
| Paper / Purpur | ✅ Supported |
| Mohist / Arclight | ✅ Supported |
| Folia | ✅ Supported with region-aware scheduling |
| Sponge / SpongeVanilla | ✅ Native Sponge entry point included in the unified distribution |

**Minecraft versions:** `1.16.1 – latest`

**Java:** 11+ for the Bukkit build; use a Java version supported by your Sponge server for Sponge.

**Required dependencies:** none. CoreProtect, Spark, LuckPerms and claim-protection plugins are optional integrations.

---

## 📋 **Commands**

Main command: `/redstonedetector`; aliases: `/rd`, `/reddetect`.

| Command | Description |
| --- | --- |
| `/rd gui` | Open the live dashboard |
| `/rd status` | Show server TPS, MSPT and freeze status |
| `/rd info` | Show information about your current chunk |
| `/rd history [limit]` | View recent automatic and manual chunk freezes |
| `/rd scan` | Start a chunk scan |
| `/rd scan cancel` | Cancel the running scan |
| `/rd throttle <2\|4>` | Limit hopper transfer speed in the current chunk; world/chunk coordinates can also be supplied |
| `/rd unthrottle` | Remove hopper throttling from the current or specified chunk |
| `/rd freeze` / `/rd unfreeze` | Enable or disable global redstone freeze |
| `/rd redstone freeze` | Freeze redstone |
| `/rd redstone unfreeze` | Unfreeze redstone |
| `/rd redstone status` | Show redstone freeze status |
| `/rd stopredstone` | Emergency redstone stop |
| `/rd analyze <player>` | Query player activity in tracked chunks (CoreProtect on Bukkit; session history on Sponge) |
| `/rd report [hours]` | Export a top-10 chunk report to CSV and, if configured, Discord |
| `/rd mark <world> <chunkX> <chunkZ> <label\|clear>` | Add or clear a chunk label |
| `/rd profile <world> <chunkX> <chunkZ> [seconds]` | Start a Spark profile annotated with the selected chunk |
| `/rd hologram <world> <chunkX> <chunkZ> [label]` | Display a visual chunk marker |
| `/rd notify <on\|off>` | Enable or disable personal chat alerts |
| `/rd lang [code]` | Show or change the language |
| `/rd reload` | Reload configuration files |
| `/rdcancel` | Cancel chat input where supported |

Some commands and arguments differ slightly between Bukkit-based platforms and Sponge. Use `/rd` help on your server for the exact syntax and permissions available on that platform.

---

## 🔐 **Permissions**

| Permission | Description | Default |
| --- | --- | --- |
| `redstonedetector.admin` | Full access to plugin administration | OP |
| `redstonedetector.command` | Base command access | OP |
| `redstonedetector.gui` | Dashboard and chunk information | OP |
| `redstonedetector.scan` | Start and cancel scans | OP |
| `redstonedetector.freeze` | Freeze and unfreeze redstone | OP |
| `redstonedetector.reload` | Reload configuration | OP |
| `redstonedetector.analyze` | Run player activity analysis | OP |
| `redstonedetector.report` | Export chunk reports and manage labels | OP |
| `redstonedetector.profile` | Start diagnostic profiles and display markers | OP |
| `redstonedetector.notify` | Use personal alert controls | true |

---

## ⚙️ **Configuration**

Configuration is split into `config.yml`, `performance.yml`, `blocks.yml`, `gui.yml` and the `lang/` folder.

- **Detection** — critical TPS, activity limits, entity limits, freeze duration and chunk-data retention.
- **Performance** — scan interval, chunks processed per tick, low-TPS scanning, loaded-chunk-only scanning, statistics cache and scan cooldown.
- **Smart freeze** — automatic-freeze thresholds, update score, server MSPT threshold and automatic-unfreeze duration.
- **Sculk and trapdoor detectors** — sensitivity, activation/toggle thresholds, group or cluster size, loop window, repeat bursts and freeze radius.
- **Protection** — claim-owner exclusions, whitelisted chunks and owners, and the `only-foreign-farms` option.
- **LuckPerms** — optional group-specific minimum updates, mechanisms and MSPT thresholds.
- **Hopper throttling** — manual throttling and optional automatic throttling based on TPS and hopper activity.
- **Notifications and Discord** — nearby-player radius, join prompt, personal preferences and webhook settings.
- **Reports** — metric sampling interval and history retention.

---

## 🌍 **Available languages (13)**

- 🇬🇧 English (`en_us`)
- 🇷🇺 Russian (`ru_ru`)
- 🇺🇦 Ukrainian (`uk_ua`)
- 🇩🇪 German (`de_de`)
- 🇫🇷 French (`fr_fr`)
- 🇪🇸 Spanish (`es_es`)
- 🇮🇹 Italian (`it_it`)
- 🇳🇱 Dutch (`nl_nl`)
- 🇵🇱 Polish (`pl_pl`)
- 🇧🇷 Portuguese, Brazil (`pt_br`)
- 🇹🇷 Turkish (`tr_tr`)
- 🇯🇵 Japanese (`ja_jp`)
- 🇨🇳 Chinese, Simplified (`zh_cn`)

All locale files use the same key structure. With `per-player-language: true`, each player sees plugin messages in their detected client language. Missing translation keys fall back to English.

---

## 💡 **Development & support**

- Found a bug or have an idea? → [Discord](https://discord.gg/PXDzCQZUch)
- Want to help translate? → the `#translation` channel on Discord
- Want to contribute? → [GitHub](https://github.com/Stepanyaa/RedstoneDetector)

**License:** MIT

> #### ⚠️ **A note from the developer**
>
> This plugin started as a personal solution for my private servers and is now free for everyone. It is in **active development**, and your feedback shapes it — please report issues and share ideas on Discord!

---

# 🇷🇺 Русская версия

# **🔴 RedstoneDetector 1.4.0** — автоматическая защита от лаг-машин ⚡🛡️

Находите и останавливайте редстоун лаг-машины **до того**, как игроки начнут жаловаться на TPS. **RedstoneDetector** отслеживает активность и примерную нагрузку каждого чанка, распознаёт характерные схемы механизмов и может автоматически приостанавливать чанки, создающие чрезмерную нагрузку, пока остальная часть сервера продолжает работать.

Больше не нужно летать по карте и угадывать, какая ферма просаживает TPS. Плагин показывает мир, координаты чанка, тип машины, активность блоков, обновления в секунду и оценку влияния на MSPT, а также предоставляет инструменты для поиска и устранения проблемы.

> 💡 **Что нового в 1.4.0**
>
> - Анализ топологии механизмов по игровым событиям: циклы передачи предметов через воронки, схемы типа летающих машин, петли компараторов, часы на наблюдателях и схемы, похожие на quasi-connectivity.
> - Дополнительные счётчики активности: воронки, скалк-сенсоры, люки, крафтеры, раздатчики/выбрасыватели и транспортировка предметов.
> - Необязательные интеграции с WorldGuard, GriefPrevention, Lands и LuckPerms.
> - Новые инструменты диагностики и администрирования: анализ игроков через CoreProtect, профилирование Spark, CSV-отчёты, метки чанков, визуальные маркеры и ограничение скорости воронок.
> - SQLite для данных чанков на Bukkit/Paper/Folia с импортом из прежнего YAML-хранилища; история метрик также записывается в CSV.
> - Сводные уведомления о заморозке, информация об игроках поблизости и очередь Discord webhook с обработкой ограничений частоты запросов.

[![Discord](https://img.shields.io/badge/Discord-Join-blue?logo=discord&logoColor=white)](https://discord.gg/PXDzCQZUch)
[![YouTube](https://img.shields.io/badge/YouTube-Subscribe-red?logo=youtube&logoColor=white)](https://www.youtube.com/@Stepanyaa)
[![GitHub](https://img.shields.io/badge/GitHub-Repo-yellow?logo=github&logoColor=white)](https://github.com/Stepanyaa/RedstoneDetector)
[![Modrinth](https://img.shields.io/badge/Modrinth-Download-1bd96a?logo=modrinth&logoColor=white)](https://modrinth.com/project/redstonedetector)
[![FastStats](https://img.shields.io/badge/FastStats-Metrics-orange)](https://faststats.dev/project/redstonedetector)

---

## 🚀 **Почему RedstoneDetector?**

- 🔍 **Анализ нагрузки чанков** — ранжирование по счётчикам активности и оценке влияния на MSPT, а не только по количеству блоков
- 🧊 **Реальная приостановка механизмов** — поддерживаемые механизмы действительно приостанавливаются, а не просто скрываются предупреждения
- 🤖 **Автоматическая защита от лаг-машин** — плагин может замораживать чанки с длительной чрезмерной активностью или заметным вкладом в низкий TPS, а затем автоматически снимать заморозку
- 🧠 **Распознавание схем машин** — определение характерных паттернов по событиям: циклы воронок, часы на наблюдателях, петли компараторов и схемы, похожие на летающие машины
- 🐛 **Отдельный детектор скалк-сенсоров** — отслеживание чрезмерных срабатываний, петель вибраций, синхронных групп и серий повторов
- 🚪 **Отдельный детектор люков** — быстрые переключения, кластеры и всплески активности от редстоуна
- 🌐 **Глобальная заморозка** — остановка и возобновление редстоун-активности на всём сервере
- 📊 **Живая панель** — автоматическое обновление состояния сервера и данных чанков без постоянного переоткрытия меню
- 🧾 **История заморозок** — просмотр последних автоматических и ручных заморозок чанков
- 🛡️ **Интеграции защиты территорий** — получение информации о владельцах и возможность не замораживать собственные/защищённые фермы
- 🔬 **Инструменты администратора** — анализ CoreProtect, профилирование Spark, CSV-отчёты, метки и визуальные маркеры чанков
- 🌍 **13 встроенных языков** — с автоматическим определением языка клиента каждого игрока
- 🧩 **Несколько платформ** — Bukkit/Spigot/Paper/Purpur/Mohist/Arclight/Folia и Sponge

> Распознавание машин основано на игровых событиях и эвристиках. Плагин анализирует наблюдаемую активность и топологию, но не сканирует полностью каждый блок и не моделирует весь внутренний движок обновления редстоуна Minecraft.

---

## 🧊 **Система заморозки**

### 🤖 Автоматическая остановка

- Чанк может замораживаться, когда сервер испытывает нагрузку, а сам чанк остаётся дорогим несколько секунд подряд.
- Чрезмерно активные чанки могут замораживаться независимо от порога TPS (`auto-freeze-updates-per-second`, по умолчанию `800`).
- Детекторы скалка и люков могут запускать заморозку найденного чанка или настраиваемого радиуса вокруг него.
- Заморозка автоматически снимается через `auto-unfreeze-seconds` (по умолчанию `60`), после чего чанк можно оценить повторно.
- Приостановка и восстановление распределяются по тикам, чтобы большая ферма не вызывала дополнительный резкий скачок нагрузки.
- Скалк-сенсоры, откалиброванные сенсоры и шрайкеры приводятся в корректное состояние при снятии заморозки.

### 🌐 Глобальная заморозка

- Останавливает редстоун-активность во всех мирах.
- Обнаружение и ранжирование продолжают работать при высокой нагрузке.
- Операция обратима: возобновление восстанавливает приостановленные механизмы.

### ✋ Ручное управление

- Глобально замораживать и размораживать редстоун.
- Просматривать и управлять чанками через GUI и команды.
- Ограничивать скорость передачи предметов через воронки в выбранном чанке.
- Удалять редстоун-блоки с возможностью восстановления там, где это поддерживается.
- Удалять сущности, кроме игроков, из чанка.
- Убирать чанк из отслеживания.

---

## 📊 **Живая панель и GUI**

- **Состояние сервера** — TPS, MSPT, подозрительные и замороженные чанки, состояние глобальной заморозки и последнее сканирование
- **Активность в секунду** — редстоун, поршни, воронки, наблюдатели, компараторы, скалк-сенсоры, люки, крафтеры, раздатчики/выбрасыватели, запланированные обновления, сущности и блок-сущности
- **Активные обнаружения** — действующие заморозки, отслеживание скалка и люков, приостановленные чанки
- **Рейтинг чанков** — сортировка по примерной нагрузке на сервер, обновлениям в секунду, механизмам или сущностям
- **Информация о чанке** — мир, координаты, компоненты, активность, примерная нагрузка, детектор, тип машины и приостановленные блоки
- **Быстрые действия** — просмотр, телепорт, заморозка/разморозка, стоп/возобновление, удаление редстоуна и сущностей, исключение чанка из отслеживания
- **Автообновление** — открытый экран обновляется без пересоздания инвентаря, поэтому курсор не сбрасывается
- **История заморозок** — просмотр недавних событий и сохранённых подробностей

Распознаваемые схемы включают конструкции типа летающих машин, часы на наблюдателях, поршневые и редстоун-часы, машины быстрых обновлений, бесконечные циклы обновлений, циклы воронок и транспортировки предметов, петли компараторов и схемы, похожие на quasi-connectivity. Также работают отдельные детекторы скалка и люков.

---

## 🛡️ **Интеграции и диагностика**

- **WorldGuard** — отображение владельцев регионов и возможность исключать настроенные территории или владельцев из автоматической заморозки.
- **GriefPrevention и Lands** — необязательное получение владельцев на Bukkit-платформах.
- **Claim API для Sponge** — best-effort поддержка совместимых Sponge-плагинов, предоставляющих API поиска территории по местоположению; Bukkit-интеграции автоматически на Sponge не работают.
- **LuckPerms** — настройка порогов авто-заморозки по основной группе, с учётом контекста мира, когда он доступен.
- **CoreProtect** — `/rd analyze <player>` ищет активность игрока в отслеживаемых чанках за последние 30 дней на Bukkit-платформах и группирует результат по миру и чанку.
- **История игроков на Sponge** — `/rd analyze <player>` использует события текущих сессий, собранные RedstoneDetector (до 24 часов); это не архив CoreProtect.
- **Spark** — `/rd profile` запускает серверный профиль Spark с пометкой выбранного чанка и внутренней оценкой RedstoneDetector. Spark не предоставляет достоверный MSPT-разрез для отдельного чанка.
- **CSV и Discord-отчёты** — `/rd report [hours]` экспортирует топ-10 чанков в `reports/` и отправляет краткий отчёт в Discord, если webhook включён.
- **Метки и маркеры чанков** — `/rd mark` сохраняет метку; `/rd hologram` показывает визуальный маркер там, где это позволяет API платформы.

Интеграции необязательны. RedstoneDetector работает без CoreProtect, Spark, LuckPerms и плагинов защиты территорий. Поиск владельцев зависит от API установленного плагина и его версии.

---

## 🔔 **Уведомления**

- Личные уведомления в чате включаются самим игроком через `/rd notify <on|off>`.
- Администраторам может предлагаться включить уведомления при входе; приглашение настраивается в конфигурации.
- Событие одной машины, затронувшей несколько чанков, отправляется сводным сообщением, а не отдельной строкой для каждого чанка.
- В уведомление о заморозке можно включить игроков в настраиваемом радиусе от машины (по умолчанию `64` блока). Сам факт нахождения рядом не доказывает, кто построил или активировал механизм.
- Discord-уведомления проходят через очередь с минимальным интервалом между запросами и обработкой HTTP 429.
- Отправка через Discord webhook отключена, пока webhook не настроен и уведомления не включены.

---

## 💾 **Хранение и производительность**

- **Данные чанков Bukkit/Paper/Folia** — SQLite с автоматическим импортом из существующего `chunk-data.yml`, если база пуста. YAML сохраняется как резервная копия; если SQLite-драйвер недоступен, предусмотрен YAML fallback.
- **Хранение Sponge** — используется отдельный backend платформы.
- **История метрик** — минутные срезы записываются в `chunk-metrics.csv`; срок хранения настраивается через `reports.history-retention-days` (`0` отключает очистку).
- **Фоновые запросы** — запросы CoreProtect по игрокам и чанкам выполняются в отдельном daemon executor, чтобы уменьшить работу в серверном потоке.
- **Распределённая обработка** — сканирование и заморозка/восстановление разбиты на этапы по тикам для ограничения пиков нагрузки.

---

## ⚡ **Платформы и версии**

| Платформа | Статус |
| --- | --- |
| Bukkit / Spigot | ✅ Поддерживается |
| Paper / Purpur | ✅ Поддерживается |
| Mohist / Arclight | ✅ Поддерживается |
| Folia | ✅ Поддерживается с региональными планировщиками |
| Sponge / SpongeVanilla | ✅ Нативная точка входа Sponge включена в единую поставку |

**Версии Minecraft:** `1.16.1 – актуальная`

**Java:** 11+ для Bukkit; для Sponge используйте версию Java, поддерживаемую вашим сервером Sponge.

**Обязательные зависимости:** отсутствуют. CoreProtect, Spark, LuckPerms и плагины защиты территорий — необязательные интеграции.

---

## 📋 **Команды**

Основная команда: `/redstonedetector`; алиасы: `/rd`, `/reddetect`.

| Команда | Описание |
| --- | --- |
| `/rd gui` | Открыть живую панель |
| `/rd status` | Показать TPS, MSPT и статус заморозки |
| `/rd info` | Информация о текущем чанке |
| `/rd history [limit]` | Последние автоматические и ручные заморозки чанков |
| `/rd scan` | Запустить сканирование чанков |
| `/rd scan cancel` | Отменить текущее сканирование |
| `/rd throttle <2\|4>` | Ограничить скорость передачи предметов через воронки в текущем чанке; можно указать мир и координаты чанка |
| `/rd unthrottle` | Снять ограничение воронок в текущем или указанном чанке |
| `/rd freeze` / `/rd unfreeze` | Включить или выключить глобальную заморозку редстоуна |
| `/rd redstone freeze` | Заморозить редстоун |
| `/rd redstone unfreeze` | Разморозить редстоун |
| `/rd redstone status` | Показать статус заморозки редстоуна |
| `/rd stopredstone` | Экстренная остановка редстоуна |
| `/rd analyze <player>` | Анализ активности игрока в отслеживаемых чанках (CoreProtect на Bukkit; история сессий на Sponge) |
| `/rd report [hours]` | Экспорт топ-10 чанков в CSV и, если настроено, в Discord |
| `/rd mark <world> <chunkX> <chunkZ> <label\|clear>` | Добавить или удалить метку чанка |
| `/rd profile <world> <chunkX> <chunkZ> [seconds]` | Запустить Spark-профиль с пометкой выбранного чанка |
| `/rd hologram <world> <chunkX> <chunkZ> [label]` | Показать визуальный маркер чанка |
| `/rd notify <on\|off>` | Включить или отключить личные уведомления в чате |
| `/rd lang [code]` | Показать или сменить язык |
| `/rd reload` | Перезагрузить конфигурации |
| `/rdcancel` | Отменить ввод в чат там, где команда поддерживается |

Некоторые команды и аргументы немного отличаются между Bukkit-платформами и Sponge. Для точного синтаксиса и доступных прав используйте `/rd` help непосредственно на своём сервере.

---

## 🔐 **Права**

| Право | Описание | По умолчанию |
| --- | --- | --- |
| `redstonedetector.admin` | Полный доступ к администрированию плагина | OP |
| `redstonedetector.command` | Базовый доступ к командам | OP |
| `redstonedetector.gui` | Панель и информация о чанках | OP |
| `redstonedetector.scan` | Запуск и отмена сканирований | OP |
| `redstonedetector.freeze` | Заморозка и разморозка редстоуна | OP |
| `redstonedetector.reload` | Перезагрузка конфигурации | OP |
| `redstonedetector.analyze` | Анализ активности игроков | OP |
| `redstonedetector.report` | Экспорт отчётов и управление метками | OP |
| `redstonedetector.profile` | Запуск профилей и отображение маркеров | OP |
| `redstonedetector.notify` | Управление личными уведомлениями | true |

---

## ⚙️ **Настройка**

Конфигурация разделена на `config.yml`, `performance.yml`, `blocks.yml`, `gui.yml` и папку `lang/`.

- **Обнаружение** — критический TPS, лимиты активности, лимиты сущностей, длительность заморозки и срок хранения данных чанков.
- **Производительность** — интервал сканирования, чанков за тик, сканирование при низком TPS, только загруженные чанки, кэш статистики и кулдаун.
- **Умная заморозка** — пороги авто-заморозки, update score, порог MSPT сервера и время автоматического восстановления.
- **Детекторы скалка и люков** — чувствительность, пороги срабатываний/переключений, размер группы/кластера, окно петли, серии повторов и радиус заморозки.
- **Защита территорий** — исключения владельцев и чанков, белые списки и параметр `only-foreign-farms`.
- **LuckPerms** — минимальные пороги обновлений, механизмов и MSPT для отдельных групп.
- **Ограничение воронок** — ручной режим и необязательный автоматический режим по TPS и активности воронок.
- **Уведомления и Discord** — радиус поиска игроков поблизости, приглашение при входе, личные настройки и webhook.
- **Отчёты** — интервал записи метрик и срок хранения истории.

---

## 🌍 **Доступные языки (13)**

- 🇬🇧 English (`en_us`)
- 🇷🇺 Русский (`ru_ru`)
- 🇺🇦 Українська (`uk_ua`)
- 🇩🇪 Deutsch (`de_de`)
- 🇫🇷 Français (`fr_fr`)
- 🇪🇸 Español (`es_es`)
- 🇮🇹 Italiano (`it_it`)
- 🇳🇱 Nederlands (`nl_nl`)
- 🇵🇱 Polski (`pl_pl`)
- 🇧🇷 Português (Brasil) (`pt_br`)
- 🇹🇷 Türkçe (`tr_tr`)
- 🇯🇵 日本語 (`ja_jp`)
- 🇨🇳 简体中文 (`zh_cn`)

Все языковые файлы используют одинаковую структуру ключей. При `per-player-language: true` игроки видят сообщения плагина на автоматически определённом языке клиента. Для отсутствующих ключей используется английский fallback.

---

## 💡 **Разработка и поддержка**

- Нашли ошибку или есть идея? → [Discord](https://discord.gg/PXDzCQZUch)
- Хотите помочь с переводом? → канал `#translation` в Discord
- Хотите внести вклад? → [GitHub](https://github.com/Stepanyaa/RedstoneDetector)

**Лицензия:** MIT

> #### ⚠️ **Записка от разработчика**
>
> Плагин начинался как решение для моих частных серверов, а теперь доступен всем бесплатно. Он находится в **активной разработке**, и ваши отзывы влияют на него — сообщайте о проблемах и делитесь идеями в Discord!
