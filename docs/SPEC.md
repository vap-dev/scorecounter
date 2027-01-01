# SPEC.md — Score Counter

**Версия:** 1.17
**Изменения в 1.17:** приёмка на целевом устройстве Redmi Note 8T: замер cold start, smoke-проверка и авиарежим; код приложения и версия 1.2.8 (versionCode 11) не менялись.
**Изменения в 1.16:** итерация 14 — полировка и приёмка; проверены критерии приёмки, авиарежим, отсутствие сетевых разрешений, сборка/установка debug APK и время холодного запуска.
**Изменения в 1.15:** итерация 13 — импорт истории игры из CSV; уточнены формат, группировка строк, сопоставление игроков и обработка некорректных строк.
**Целевое устройство:** Redmi Note 8T (Android 11 / API 30, MIUI 12.5, Snapdragon 665, 4 ГБ ОЗУ)  
**Стек:** Kotlin, Jetpack Compose, Material 3, Coroutines, ViewModel + StateFlow, Room, DataStore Preferences, kotlinx.serialization  
**DI:** ручной `AppContainer` (без Hilt/Koin)  
**Сеть:** полностью отсутствует

---

## 1. Архитектура и общие принципы

### 1.1. Слои
```text
ui/         — Composable-экраны, диалоги, ViewModel (StateFlow<UiState>)
domain/     — модели предметной области (Game, Player, HistoryRecord), use-case-функции (без отдельных классов, чтобы не плодить сущности)
data/       — Room (Entity, DAO, Database), DataStore, репозитории
di/         — AppContainer
```

### 1.2. Принципы под целевое устройство
- **Один Activity** (`MainActivity`) + Compose Navigation. Никаких фрагментов.
- **Никаких фоновых сервисов, WorkManager, BroadcastReceiver** — MIUI агрессивно убивает процессы. Всё делается в `viewModelScope`.
- **Анимации — минимальные:** диалоги используют встроенную анимацию `AlertDialog`; свайп-карточки на `GameListScreen` анимируют смещение через `animate()`. Нет `AnimatedVisibility`, `AnimatedContent`, `Crossfade` и `SharedTransition`.
- **Scoped Storage (API 30):** выбор аватарки из «Сохранённых рисунков» реализован. Внутренний пикер открывается из `PlayerEditDialog` и показывает сетку локальной коллекции (6 встроенных `drawable/avatar_*` и импортированные файлы из `filesDir/avatars/`), а также кнопку «Добавить рисунок». «Добавить рисунок» открывает SAF `OpenDocument` с MIME `image/*` и сразу копирует поток в app storage; Photo Picker/PickVisualMedia и камера не используются, разрешения на галерею/камеру не добавляются. Выбранный рисунок сохраняется в `customAvatarUri` (Room), отображается в списке игроков и на экране счёта; при `customAvatarUri = null` показываются инициалы.
- **Сохранение после каждого действия:** каждое изменение счёта/игрока пишется в Room в `viewModelScope.launch` (Room сам диспатчит на IO). Никаких «отложенных» сохранений.
- **Лимит 15 игроков** проверяется в ViewModel до добавления.
- **Состав игроков принадлежит игре:** глобального пула профилей нет; игрок = строка `game_players` с `gameId`. Игрок не удаляется физически: удаление помечает строку `isDeleted`, чтобы история могла подтянуть его данные. Физически игроки удаляются только каскадом вместе с игрой.
- **Время запуска ≤ 2 с:** БД открывается лениво (`Room.databaseBuilder`), DataStore читается через `Flow`, первый экран показывает `Loading` placeholder, пока грузятся игры.

### 1.3. Ручной DI (`AppContainer`)
```kotlin
class AppContainer(context: Context) {
    val database: AppDatabase by lazy { Room.databaseBuilder(...).build() }
    val gameRepository: GameRepository by lazy { GameRepository(database.gameDao()) }
    val gamePlayerRepository: GamePlayerRepository by lazy { GamePlayerRepository(database.gamePlayerDao()) }
    val historyRepository: HistoryRepository by lazy { HistoryRepository(database.historyDao()) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepository(context.dataStore) }
}
```
`AppContainer` создаётся в `Application.onCreate()`. ViewModel'и получают зависимости через `ViewModelProvider.Factory` (фабрика внутри каждого ViewModel или общая `viewModelFactory { initializer { ... } }` из `androidx.lifecycle.viewmodel.compose`).

---

## 2. Экраны и навигация

### 2.1. Граф навигации

```text
games  ──────────────► setup/{gameId} ──────────────► counter/{gameId}
  ▲                              │                         │
  │                              ├──► history/{gameId}     ├──► history/{gameId}
  │                              │                         │        │
  │                              │                         │        └──► history/detail/{historyId}
  │                              │                         │
  │                              ◄──────── «Назад» ────────┘
  │
  └────────────────── «Завершить игру»
```

Маршруты (String):
| Маршрут | Экран | Аргументы |
|---|---|---|
| `games` | `GameListScreen` | — |
| `setup/{gameId}` | `GameSetupScreen` | `gameId: Long` |
| `counter/{gameId}` | `ScoreCounterScreen` | `gameId: Long` |
| `history/{gameId}` | `HistoryScreen` | `gameId: Long` |
| `history/detail/{historyId}` | `HistoryDetailScreen` | `historyId: Long` |

Отдельный экран настроек не планируется: параметры конкретной игры задаются на `GameSetupScreen`.

Диалоги (`PlayerEditDialog`, `ScoreInputDialog`) — **не маршруты**, а состояние внутри экрана (`remember { mutableStateOf<DialogState?> }`).

### 2.2. Описание экранов

#### 2.2.1. `GameListScreen` (стартовый)
- **ViewModel:** `GameListViewModel` → `StateFlow<GameListUiState>`.
- **UiState:** `Loading` | `Empty` | `Content(games: List<GameSummary>)`.
- **Поведение:**
  - TopAppBar: заголовок «Игры» и справа кнопка `i` → диалог «О приложении» (приложение, разработчик, версия, время сборки).
  - Если список пуст → по центру кнопка «Создать игру».
  - Если есть игры → `LazyColumn` карточек (название, дата последней игры, кол-во игроков). Внизу справа FAB «Новая игра».
  - Тап по игре → `setup/{gameId}`.
  - В TopAppBar — действие «Импорт» (SAF `OpenDocument`); экспорта в списке игр нет. После импорта показывается количество восстановленных игр.
  - Долгое нажатие + сдвиг карточки влево открывает справа красную кнопку удаления, сдвиг вправо — слева синюю кнопку истории. Кнопка удаления → подтверждение → удаление игры (игроки и история удаляются каскадно); кнопка истории → `history/{gameId}`. Если кнопка удаления открыта у одной карточки, тап по другой карточке только закрывает её и не открывает игру. Тап по самой открытой карточке тоже закрывает кнопку.
  - «Создать игру» / «Новая игра» → диалог ввода названия (TextField, кнопки «Отмена» / «Создать»). После создания — сразу `setup/{newGameId}`.
- **Данные:** `games` отсортированы по `lastPlayedAt DESC`.

#### 2.2.2. `GameSetupScreen`
- **ViewModel:** `GameSetupViewModel(gameId)`.
- **UiState:**
  ```kotlin
  data class GameSetupUiState(
      val gameName: String,
      val players: List<GamePlayerEntity>,   // текущий состав этой игры
      val initialScore: Int,                 // поле, применяется к новым игрокам
      val stepSize: Int,
      val started: Boolean,                  // startedAt != null
      val error: String?
  )
  ```
- **Поведение:**
  - TopAppBar: название игры, кнопка «Назад», иконка истории → `history/{gameId}` и действие «Экспорт» — JSON только этой игры (игроки и история) через `FileProvider`/`ACTION_SEND`.
  - `LazyColumn` — **состав игроков этой игры** (`game_players` с `isDeleted = 0`). Каждая строка: аватар, имя и `Switch` участия (`isActive`). Тап по строке → `PlayerEditDialog` (Edit) с кнопкой «Удалить». Текущий счёт в настройке **не показывается**: он появляется только на экране счёта после старта.
  - Кнопка «Добавить участника» → `PlayerEditDialog` (Create). При сохранении:
    - проверка лимита: `count(gameId) >= 15` (без мягко удалённых) → `Snackbar` «Максимум 15 участников», диалог не сохраняется;
    - иначе создаётся строка `game_players` c `score = initialScore`, `initialScore = initialScore` (текущее значение поля) и `isActive = true`.
  - `Switch` строки меняет `game_players.isActive`. Выключенный игрок остаётся в составе игры и настройке, но не показывается на экране счёта и не попадает в снимок истории.
  - Поля `initialScore` (у новой игры по умолчанию из DataStore, у уже запускавшейся — сохранённое в `games.initialScore`, в том числе после завершения) и `stepSize` (по-игровой, при отсутствии — из DataStore) — `OutlinedTextField` с числовым вводом и `IconButton` −/+ (40 dp).
    - `initialScore` применяется к **новым** добавляемым игрокам. Изменение поля не переписывает счёт уже добавленных игроков. При нажатии «Начать/Продолжить» значение сохраняется в `games.initialScore` и в DataStore; новые участники, добавленные на экране счёта, и кнопка сброса используют сохранённое значение этой игры.
    - `stepSize` — **по-игровой**: пока шаг у игры не сохраняли, показывается значение `step_size` из DataStore; при «Начать/Продолжить» шаг сохраняется в `games.stepSize`. В DataStore шаг не пишется. Кнопки `−`/`+` и `ScoreInputDialog` используют шаг этой игры.
  - Кнопка внизу:
    - нет активных игроков (`players.none { it.isActive }`) → disabled; подпись зависит от состояния — «Начать» или «Продолжить».
    - `!started` → «Начать»: `GameRepository.startSession(gameId, initialScore, stepSize)` — одна транзакция: сброс счетов всех игроков игры к `initialScore` и установка `startedAt`, `lastPlayedAt`, `initialScore`, `stepSize`. История при этом не создаётся. Переход на `counter/{gameId}`.
    - `started` → «Продолжить»: обновляет `games.lastPlayedAt`, `games.initialScore` и `games.stepSize`, **не сбрасывая** текущие счета, переход на `counter/{gameId}`.
  - Системный back → `games`.

#### 2.2.3. `ScoreCounterScreen`
- **ViewModel:** `ScoreCounterViewModel(gameId)`.
- **UiState:** `Content(gameName, players: List<PlayerUi>, query: String, dialog: DialogState?)`.
- **TopAppBar:**
  - `title = gameName`
  - actions: `+` (открывает `PlayerEditDialog` в режиме Create), `↻` (сброс), `History` (иконка часов), `🏁` (Завершить игру).
- **Состав:** на экран попадают только активные игроки (`isActive = true`).
- **Адаптивность** (по числу активных игроков):
  - **1 игрок:** карточка на весь экран, фон = `colorHex` игрока, счёт крупный (≈ 112 sp). Боковые `−`/`+` **не показываются**; только нижние `−`/`+` увеличенного размера (высота 208 dp, ширина заполняет доступное место, символ ≈ 96 sp). До краёв экрана и между кнопками — одинаковый отступ 28 dp. Шапка: аватар + имя (тап → `PlayerEditDialog` Edit).
  - **2 игрока:** `Column` из двух карточек стопкой, весом 1 каждая, фон = цвет игрока. В каждой: шапка (аватар, имя), счёт, боковые кнопки `−`/`+` ≈ 80×72 dp.
  - **3–15 игроков:** `LazyColumn`. Сверху `OutlinedTextField` «Search players…» (фильтр по имени, case-insensitive). Строка: аватар (тап → `PlayerEditDialog` Edit), имя, `−` (≥48.dp), счёт, `+` (≥48.dp). Фон строки = `colorHex` игрока.
- **Кнопки `−`/`+`:** во всех раскладках — скруглённые прямоугольники (`RoundedCornerShape(18.dp)`), не круги.
- **Цвет текста/кнопок** на фоне игрока — вычисляется по яркости `colorHex` (`Color.luminance() > 0.5` → тёмный текст, иначе светлый).
- **Действия:**
  - `+`/`−` → `viewModel.changeScore(playerId, +stepSize / -stepSize)` → немедленная запись в Room.
  - Тап по счёту → `ScoreInputDialog` (текущее значение, −/+ на `stepSize`, «Сохранить»).
  - Тап по аватару/имени → `PlayerEditDialog` (Edit) — тот же диалог, что и при создании, с кнопкой «Удалить».
  - **Удаление игрока** (кнопка в диалоге Edit) → `GamePlayerRepository.removePlayer(playerId)` ставит `game_players.isDeleted = 1` и `isActive = 0`; игрок исчезает из состава и экрана счёта, но строка остаётся для истории. Экран перестраивается (например, 2 → 1 игрок).
  - `↻` «Сбросить счётчики» → **создать снимок истории** (`HistoryEntity` с `playersJson` текущих очков) **и затем** сбросить все `score` к `games.initialScore` — значению, сохранённому для этой игры при «Начать/Продолжить». Остаёмся на экране.
  - `🏁` «Завершить игру» → диалог подтверждения «Завершить игру? Текущие очки сохранятся в историю.» → при подтверждении: одной транзакцией создать снимок истории и снять `games.startedAt` (`NULL`), **не** меняя счета, перейти на `games` (`popBackStack("games", inclusive = false)`). После повторного открытия игры setup показывает «Начать».
  - `+` в TopAppBar → `PlayerEditDialog` (Create) **напрямую**, без промежуточного диалога выбора; лимит 15 проверяется в ViewModel до открытия/сохранения.
  - `History` → `history/{gameId}`.
- **Поиск:** `query` хранится в ViewModel (переживает рекомпозицию), фильтрация — в `players.filter { it.name.contains(query, ignoreCase = true) }`.
- **Запланированная доработка «Не выключать экран»:** пока открыт этот экран, экран не гаснет по системному таймауту (`FLAG_KEEP_SCREEN_ON` / `LocalView.current.keepScreenOn`). При уходе с экрана флаг снимается; системный таймаут и разрешения не меняются.

**Различия кнопок сброса и завершения:**

| Кнопка | История | Счета | Сессия | Навигация |
|---|---|---|---|---|
| `↻` Сбросить счётчики | снимок создаётся | → `games.initialScore` | остаётся активной | остаёмся на `counter` |
| `🏁` Завершить игру | снимок создаётся | не меняются | снимается (`startedAt = NULL`) | → `games` |

#### 2.2.4. `HistoryScreen`
- **ViewModel:** `HistoryViewModel(gameId)`.
- **UiState:** `Loading` | `Empty` | `Content(records: List<HistoryRecordUi>)`.
- **Поведение:** `LazyColumn` записей (дата `finishedAt` в формате `dd.MM.yyyy HH:mm`, название игры, краткий список участников). Имя, цвет и аватар участника берутся из текущей строки `game_players` по `playerId`, включая мягко удалённых игроков; счёт остаётся значением из снимка. Тап → `history/detail/{historyId}`. Иконка корзины → подтверждение → удаление. В TopAppBar — действие «Импорт» (SAF `OpenDocument`, CSV, см. итерацию 13); пересылка CSV доступна при непустой истории.
- **Данные:** `history` WHERE `gameId = :gameId` ORDER BY `finishedAt DESC`.

#### 2.2.5. `HistoryDetailScreen`
- **ViewModel:** `HistoryDetailViewModel(historyId)`.
- **UiState:** `Content(record: HistoryRecordUi)`.
- **Поведение:** заголовок — название игры и дата; список участников с итоговыми очками (имя, цвет, аватар, счёт). Данные профиля подтягиваются по `playerId`; счёт — из снимка. Кнопка удаления в TopAppBar.

#### 2.2.6. Настройки
Отдельный экран настроек не планируется. `stepSize` и `initialScore` настраиваются только на экране конкретной игры (`GameSetupScreen`) и сохраняются в `games.stepSize` и `games.initialScore`. DataStore `step_size` и `initial_score` — значения по умолчанию (см. разделы 3.2–3.3).

### 2.3. Диалоги

#### `PlayerEditDialog` — единый для Create и Edit

Один Composable, режим определяется значением `player` (`null` — Create, иначе Edit).

**Общие элементы:**
- Заголовок «Новый участник» / «Изменить участника» и кнопка `X` — закрыть без сохранения;
- `OutlinedTextField` имени;
- Блок «Цвет»: цветовой круг (`Canvas`; угол задаёт hue, радиус — saturation) и сетка 10 фиксированных оттенков (5 светлых, 5 тёмных). На выбранном фиксированном оттенке — галочка, рядом с заголовком — превью текущего цвета.
- Блок «Аватар»: превью (рисунок или инициалы) и кнопка «Выбрать рисунок», открывающая внутренний пикер «Сохранённые рисунки». Встроенные `R.drawable.avatar_*` доступны как первые рисунки коллекции (см. ниже).
- Нижний ряд действий: **«Удалить»** с корзиной (только в режиме Edit), «Отмена» и «Сохранить».

**Поведение:**
- **Create:**
  - «Сохранить» → проверка лимита 15 (в ViewModel) → `GamePlayerRepository.addPlayer(gameId, name, colorHex, avatarResId, customAvatarUri, initialScore)`.
  - `initialScore` берётся из поля `GameSetupScreen` (на `ScoreCounterScreen` — из DataStore `initial_score` как дефолт).
- **Edit:**
  - Открывается по тапу на игрока на `GameSetupScreen` и `ScoreCounterScreen`.
  - «Сохранить» → `GamePlayerRepository.updatePlayer(playerId, name, colorHex, avatarResId, customAvatarUri)`.
  - **Удалить** → диалог подтверждения «Удалить игрока из игры?» → «Удалить» → `GamePlayerRepository.removePlayer(playerId)` (мягкое удаление: `isDeleted = 1`, `isActive = 0`); закрыть `PlayerEditDialog`. Запись игрока остаётся в БД для истории и удаляется только вместе с игрой.

**«Сохранённые рисунки»:**
- В `PlayerEditDialog` — кнопка «Выбрать рисунок».
- Кнопка открывает внутренний пикер «Сохранённые рисунки»: сетка локальной коллекции (встроенные рисунки + `filesDir/avatars/`), кнопка «Добавить рисунок» и «Сбросить на стандартную».
- «Добавить рисунок» открывает SAF `ActivityResultContracts.OpenDocument` с MIME `image/*`, копирует выбранное изображение в `filesDir/avatars/` и добавляет его в коллекцию. Photo Picker/PickVisualMedia, камера и runtime-разрешения не используются.
- Выбранный рисунок сохраняется в `customAvatarUri` (Room), отображается в списке игроков и на экране счёта; при `null` показываются инициалы.

> `AddPlayerDialog` **удалён**. Кнопка `+` в TopAppBar `ScoreCounterScreen` и «Добавить участника» на `GameSetupScreen` открывают `PlayerEditDialog` в режиме Create.

#### `ScoreInputDialog`
- Поле ввода целого числа (`KeyboardType.Number`, допускается `-`).
- Кнопки `−` / `+` меняют значение на `stepSize`.
- «Сохранить» — применяет; `X` — закрывает без изменений.
- Открывается по тапу на счёт.

#### Диалог подтверждения «Завершить игру»
- Текст: «Завершить игру? Текущие очки сохранятся в историю.»
- Кнопки: «Отмена» / «Завершить».
- При подтверждении: снимок в `history` + `games.startedAt = NULL` одной транзакцией → `popBackStack("games", inclusive = false)`.

---

## 3. Модель данных и локальное хранилище

### 3.1. Room

**База:** `AppDatabase` (version 7, `exportSchema = false`). Миграции 1→2→3→4→5→6→7 сохраняют данные: в v2 добавляются профили и история, в v3 профили удаляются и добавляется `games.startedAt`, в v4 — `game_players.isActive`, в v5 — `games.initialScore`, в v6 — `games.stepSize`, в v7 — `game_players.isDeleted` и привязка старых записей истории к `playerId`.

#### `GameEntity` → `games`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `name` | `String` | обязательное, не пустое |
| `createdAt` | `Long` | epoch millis |
| `lastPlayedAt` | `Long` | epoch millis, обновляется при старте сессии |
| `startedAt` | `Long?` | `null` — сессия ещё не запускалась или уже завершена; заполняется при нажатии «Начать» на setup и очищается при завершении игры. Используется для различения кнопки «Начать» / «Продолжить» |
| `initialScore` | `Int` | стартовый счёт, сохранённый для игры при «Начать/Продолжить»; источник для сброса и новых участников этой игры |
| `stepSize` | `Int?` | шаг изменения очков конкретной игры; `null` — шаг ещё не сохраняли, действует значение `step_size` из DataStore |

#### `GamePlayerEntity` → `game_players` (единственная таблица игроков)
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `gameId` | `Long` FK → `games.id` CASCADE | индекс |
| `name` | `String` | |
| `colorHex` | `String` | `#RRGGBB` |
| `avatarResId` | `Int` | `R.drawable.avatar_*` |
| `customAvatarUri` | `String?` | URI рисунка из коллекции приложения: `builtin://avatar_*` для встроенного или `file://` для импортированного из `filesDir/avatars/`; `null` — показывать инициалы |
| `score` | `Int` | текущий счёт |
| `initialScore` | `Int` | стартовое значение, с которым игрок был добавлен (при сбросе синхронизируется с `games.initialScore`) |
| `isActive` | `Boolean` | участие в текущей партии; по умолчанию `true` |
| `isDeleted` | `Boolean` | мягкое удаление: игрок скрыт из состава и счёта, но остаётся для истории; по умолчанию `false` |

> Таблица `player_profiles`, поле `profileId`, `PlayerProfileEntity`, `PlayerProfileDao` **удалены**. Глобального пула профилей нет.

#### `HistoryEntity` → `history`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `gameId` | `Long` FK → `games.id` CASCADE | индекс |
| `gameName` | `String` | денормализация |
| `finishedAt` | `Long` | epoch millis |
| `playersJson` | `String` | `kotlinx.serialization` JSON: `List<HistoryPlayer>` |

```kotlin
@Serializable
data class HistoryPlayer(
    val playerId: Long? = null,   // новые снимки хранят только playerId и score
    val name: String = "",        // legacy-поля только для старых снимков
    val colorHex: String = "",
    val avatarResId: Int = 0,
    val score: Int
)
```

> Для новых снимков в JSON пишутся только `playerId` и `score`. Профиль (имя, цвет, аватар) при показе истории читается из `game_players` по `playerId`; поэтому переименование игрока сразу отражается в истории. Мягко удалённые игроки остаются доступны для этого чтения. Legacy-поля сохраняются только у старых снимков, которые не удалось однозначно привязать к игроку.

#### DAO (ключевые методы)
- `GameDao`: `observeAll(): Flow<List<GameEntity>>`, `insert(game): Long`, `startSession(id, ts, initialScore)`, `getById(id): GameEntity?`.
- `GamePlayerDao`: `observeByGame(gameId): Flow<List<GamePlayerEntity>>` (без удалённых), `observeAllByGame(gameId)` (включая мягко удалённых — для истории), `observeActiveByGame(gameId)`, `insert(player): Long`, `updateScore(playerId, score)`, `updatePlayer(playerId, name, colorHex, avatarResId)`, `updateActive`, `softDeleteById(playerId)`, `resetScores(gameId, initialScore)` (без удалённых), `countByGame(gameId): Int` (без удалённых), `getByGame(gameId): List<GamePlayerEntity>`, `getActiveByGame(gameId)`.
- `HistoryDao`: `observeByGame(gameId): Flow<List<HistoryEntity>>`, `insert(history): Long`, `deleteById(id)`, `getById(id): HistoryEntity?`.

### 3.2. DataStore Preferences

Файл `settings.preferences_pb`:
| Ключ | Тип | По умолчанию |
|---|---|---|
| `step_size` | `Int` | `1` |
| `initial_score` | `Int` | `0` |

`SettingsRepository`:
```kotlin
val stepSize: Flow<Int>
val initialScore: Flow<Int>
suspend fun setStepSize(value: Int)
suspend fun setInitialScore(value: Int)
```

`step_size` — общий шаг по умолчанию: он подставляется в setup игры, у которой `games.stepSize = null`. В текущей версии `setStepSize()` из UI не вызывается, потому что шаг меняется только на экране игры и сохраняется в `games.stepSize`. `initial_score` — значение по умолчанию для поля стартового счёта новой игры.

### 3.3. Семантика `initialScore` и `stepSize`

| Где | Что значит | Когда используется |
|---|---|---|
| `settings.initialScore` (DataStore) | значение по умолчанию для поля на `GameSetupScreen` новой игры | подставляется в `OutlinedTextField` при открытии setup новой игры |
| `games.initialScore` (Room) | стартовый счёт конкретной игры | сохраняется при «Начать/Продолжить», показывается в setup игры, которая уже запускалась (включая завершённую), применяется к новым участникам, при сбросе и при новом «Начать» |
| `game_players.initialScore` (Room) | стартовое значение игрока | синхронизируется с `games.initialScore` при сбросе; для сброса больше не используется |

Кнопка сброса читает только `games.initialScore` этой игры и DataStore не изменяет.

`stepSize`:

| Где | Что значит | Когда используется |
|---|---|---|
| `settings.stepSize` (DataStore) | общий шаг по умолчанию | показывается в setup игры, у которой шаг ещё не сохраняли |
| `games.stepSize` (Room) | шаг конкретной игры | сохраняется при «Начать/Продолжить»; используется на экране счёта, в `ScoreInputDialog` и для новых участников этой игры |

При смене шага на одном экране setup он не влияет на другие игры; в DataStore шаг из setup не пишется.

### 3.4. Репозитории

- `GameRepository` — CRUD игр, `createGame(name)`, `observeGames()`, `startSession(gameId, initialScore, stepSize)` (транзакция: сброс счетов игроков + установка `startedAt`, `lastPlayedAt`, `initialScore`, `stepSize`), `continueSession(gameId, initialScore, stepSize)` (обновляет `lastPlayedAt`, `initialScore` и `stepSize`, счета не меняет).
- `GamePlayerRepository` — `observePlayers(gameId)` (без удалённых), `observeAllPlayers(gameId)` (включая удалённых — для истории), `observeActivePlayers(gameId)`, `addPlayer(gameId, name, colorHex, avatarResId, customAvatarUri, initialScore): Long` (создаёт одну строку; `score = initialScore`), `updatePlayer(playerId, name, colorHex, avatarResId, customAvatarUri)`, `setActive(playerId, isActive)`, `removePlayer(playerId)` (мягкое удаление), `changeScore(playerId, delta)`, `setScore(playerId, score)`, `resetAll(gameId)` (транзакция: снимок активных + `resetScores(gameId, game.initialScore)`), `finishSession(gameId)` (транзакция: снимок активных + `games.startedAt = NULL`, счета не меняются), `count(gameId)`.
- `HistoryRepository` — `snapshot(gameId, gameName, players)`, `observeByGame(gameId)`, `delete(id)`, `get(id)`, `importCsv(gameId, csv)` (транзакционная вставка новых записей из CSV).
- `SettingsRepository` — см. выше.
- `ProfileRepository` — **удалён**.

> **Важно:** `resetAll` выполняется в одной транзакции Room (`database.withTransaction { ... }`): сначала вставка `HistoryEntity`, потом `resetScores(gameId, game.initialScore)`. Завершение игры (`finishSession`) тоже транзакционно: вставка `HistoryEntity` + `games.startedAt = NULL`, счета не трогаются. Старт новой сессии (`startSession`) транзакционно сбрасывает счета игроков и устанавливает `startedAt`; история не создаётся.

---

## 4. Пошаговый план реализации (по одному экрану за итерацию)

### Итерация 0 — Каркас проекта
- Gradle-модуль `app`, `compileSdk 34`, `minSdk 26`, `targetSdk 34`.
- Зависимости: Compose BOM, Material3, Navigation Compose, Lifecycle ViewModel Compose, Room (runtime, ktx, compiler через KSP), DataStore Preferences, kotlinx.serialization.
- `Application` + `AppContainer`.
- `MainActivity` с `NavHost` и пустым `GameListScreen`-заглушкой.
- **Готово, если:** debug APK собирается и запускается на Redmi Note 8T, показывает пустой экран.

### Итерация 1 — Слой данных
- Все Entity, DAO, `AppDatabase`, `SettingsRepository`, репозитории. Таблицы: `games` (с `startedAt`), `game_players` (без `profileId`), `history`. `player_profiles` **не создаётся**.
- Юнит-тест (или ручная проверка через `Room.inMemoryDatabaseBuilder`) на: создание игры, добавление игрока в игру, изменение счёта, снимок истории, сброс по `games.initialScore`.
- **Готово, если:** тесты/проверка проходят, БД создаётся, DataStore читается.

### Итерация 2 — `GameListScreen`
- `GameListViewModel`, `GameListUiState`, `GameListScreen`.
- Диалог создания игры, переход на `setup/{gameId}`.
- **Готово, если:** можно создать игру, она появляется в списке после перезапуска, тап ведёт на setup-заглушку.

### Итерация 3 — `GameSetupScreen`
- `GameSetupViewModel`, экран состава игры (`LazyColumn` `game_players`) + «Добавить участника» → `PlayerEditDialog` (Create); тап по строке → `PlayerEditDialog` (Edit); лимит 15; поля `initialScore`/`stepSize`; кнопка «Начать»/«Продолжить» по `startedAt`.
- Создание `game_players` при добавлении участника (одна строка на игрока); `GameRepository.startSession(gameId, initialScore, stepSize)` при старте; переход на `counter/{gameId}` без удаления меню игры из стека.
- **Готово, если:** можно добавлять/редактировать/удалять участников игры, задать параметры, начать сессию; лимит 15 соблюдается; данные переживают перезапуск; кнопка переключается «Начать» → «Продолжить» после старта.

### Итерация 4 — `ScoreCounterScreen` (базовый, 3–15 игроков)
- `ScoreCounterViewModel`, `ScoreCounterUiState`.
- `LazyColumn` строк с аватаром, именем, `−`, счётом, `+`; фон строки = цвет игрока; контрастный текст.
- Поле поиска.
- `−`/`+` меняют счёт на `stepSize` и пишут в Room.
- **Готово, если:** счета меняются, сохраняются после перезапуска, поиск фильтрует, 15 игроков не тормозят.

### Итерация 5 — `ScoreCounterScreen` (адаптив 1 и 2 игроков)
- Условный рендер: активных игроков `1` → полноэкранный блок; `2` → две карточки стопкой; иначе — список из итерации 4.
- Для 1 игрока боковые кнопки скрыты, нижние увеличены (высота 208 dp, ширина до краёв экрана с отступом 28 dp); для списка кнопки ≥ 48.dp. Все `−`/`+` — скруглённые прямоугольники.
- **Готово, если:** при 1/2/3+ игроках экран перестраивается корректно, кнопки нужного размера, текст читаем.

### Итерация 6 — `PlayerEditDialog`
- Единый диалог Create/Edit: заголовок с X, TextField имени, цветовой круг Canvas + сетка 10 оттенков с галочкой, превью аватарки + кнопка «Выбрать рисунок», нижний ряд с корзиной (только в режиме Edit), «Отмена» и «Сохранить». Выбор из сохранённых рисунков реализован в итерации 10.
- В режиме Edit: кнопка «Удалить» → подтверждение → `removePlayer(playerId)`; игрок исчезает из `game_players` (глобальных профилей нет).
- **Готово, если:** изменения имени/цвета/аватарки сохраняются и отражаются на экране подсчёта и setup; удаление убирает игрока из текущей игры; лимит 15 соблюдается при создании.

### Итерация 7 — `ScoreInputDialog` + сброс + завершение + `+` в TopAppBar
- Диалог ручного ввода счёта (−/+ на `stepSize`, «Сохранить», X).
- Кнопка «Сбросить счётчики» (`↻`): снимок в `history` + `resetAll(gameId)` → счета = `games.initialScore`, остаёмся на экране.
- Кнопка «Завершить игру» (`🏁`): диалог подтверждения → снимок в `history` + снятие активной сессии → счета не меняются → возврат на `games`; повторное открытие игры показывает «Начать».
- `+` в TopAppBar → `PlayerEditDialog` (Create) напрямую, лимит 15.
- **Готово, если:** ручной ввод работает; сброс создаёт запись истории и сбрасывает счета к `games.initialScore`; завершение создаёт запись истории, не меняет счета, снимает активную сессию и возвращает на список игр; после завершения игра открывается с кнопкой «Начать», причём «Начать» сбрасывает счета, а «Продолжить» — нет; добавление игрока соблюдает лимит.

### Итерация 8 — `HistoryScreen` + `HistoryDetailScreen`
- `HistoryViewModel`, список записей для игры, удаление, переход к деталям.
- `HistoryDetailViewModel`, детальный просмотр, удаление.
- **Готово, если:** история показывает только записи выбранной игры, детали открываются, удаление работает, JSON-снимок парсится корректно.

### Итерация 9 — Не выключать экран на экране игры (запланировано)
- На `ScoreCounterScreen` удерживать экран включённым через `WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON` (в Compose — `LocalView.current.keepScreenOn = true` в `DisposableEffect` с `onDispose { keepScreenOn = false }` или эквивалент).
- При уходе с экрана игры флаг снимается. При переключении в другое приложение/окно флаг не действует; системный таймаут не меняется, восстанавливать ничего не нужно.
- Новые разрешения, `WRITE_SETTINGS`, изменение системного `SCREEN_OFF_TIMEOUT` и записи в манифест не добавляются. Главный экран, экран подготовки игры и другие экраны не затрагиваются.
- **Готово, если:** на экране подсчёта экран не гаснет по системному таймауту; после ухода с экрана флаг снят; на остальных экранах поведение прежнее; разрешения и системный таймаут не изменены.

### Итерация 10 — Выбор аватарки из сохранённых рисунков (реализовано)
- В `PlayerEditDialog` — кнопка «Выбрать рисунок»; открывается внутренний пикер «Сохранённые рисунки» (сетка коллекции и «Добавить рисунок»).
- Импорт через SAF `OpenDocument` (`image/*`) копирует изображение в `filesDir/avatars/`; Photo Picker/PickVisualMedia и камера не используются, новые разрешения не добавляются.
- Выбранный рисунок хранится в `customAvatarUri` и показывается в списке игроков и на экране счёта; при `null` показываются инициалы.
- **Готово, если:** рисунок импортируется без новых разрешений, выбирается в `PlayerEditDialog`, сохраняется после перезапуска, отображается в списке игроков и на экране счёта, а сброс возвращает инициалы.

### Итерация 11 — Пересылка истории как CSV (реализовано)
- В `HistoryScreen` — действие «Переслать CSV»: выгружает всю историю выбранной игры в CSV и открывает системную share-панель.
- CSV: UTF-8 с BOM (`EF BB BF`, символ `\uFEFF`) в начале файла; BOM не является частью заголовка. Разделитель `,`, переводы строк CRLF, заголовок `Дата,Игра,Участник,Счёт`.
- Одна строка на участника; записи идут в порядке `finishedAt DESC`, участники внутри записи — в порядке снимка. Дата — локальная, в формате `dd.MM.yyyy HH:mm`.
- Экранирование по RFC 4180: поля с запятой, кавычкой, CR или LF заключаются в двойные кавычки, кавычки внутри поля удваиваются. Запись без участников выгружается строкой с пустыми полями «Участник» и «Счёт».
- Файл создаётся в `cacheDir/exports/scorecounter-history-<timestamp>.csv` и передаётся через `FileProvider` (`${applicationId}.fileprovider`) + `ACTION_SEND` с MIME `text/csv` и `FLAG_GRANT_READ_URI_PERMISSION`.
- При пустой истории действие недоступно. Если приложение для пересылки не найдено, показывается сообщение; новые разрешения не запрашиваются.
- **Готово, если:** CSV со всеми записями выбранной игры формируется и передаётся через share-панель; приложение не запрашивает сетевые разрешения.

### Итерация 12 — Экспорт одной игры и импорт игр (реализовано)
- Экспорт: одна выбранная игра из её меню (`setup/{gameId}`), её игроки и история в JSON-файле UTF-8 **без BOM**; в `games` один объект. В списке игр экспорт отсутствует, там остаётся только импорт. Имя `scorecounter-<название игры>-<yyyyMMdd-HHmmss-SSS>.json` в `cacheDir/exports/`: недопустимые символы заменяются на `_`, пустое название — `game`, длина названия ограничена 40 символами. Передача через существующий `FileProvider` (`${applicationId}.fileprovider`, cache-path `exports/`) + `ACTION_SEND` с MIME `application/json`, `FLAG_GRANT_READ_URI_PERMISSION` на самом `ACTION_SEND` и `ClipData`; подпись — «Экспорт игры «<название>» — ScoreCounter». `AndroidManifest.xml` и `file_paths.xml` не изменяются, новые разрешения не добавляются. При отсутствии приложения для отправки или игры показывается сообщение.
- Импорт: SAF `OpenDocument` (MIME: `application/json`, `text/plain`, `application/octet-stream`, `*/*`) из списка игр; файл читается целиком, BOM в начале допускается и снимается перед разбором. Файл может содержать одну или несколько игр. Формат (версия 1):
  ```json
  {
    "format": "scorecounter-games",
    "version": 1,
    "exportedAt": 1700000000000,
    "games": [
      {
        "id": 1,
        "name": "Покер",
        "createdAt": 1700000000000,
        "lastPlayedAt": 1700000000000,
        "startedAt": null,
        "initialScore": 0,
        "stepSize": 1,
        "players": [
          {
            "id": 10,
            "name": "Иван",
            "colorHex": "#112233",
            "avatarResId": 1,
            "customAvatarUri": "builtin://avatar_1",
            "score": 0,
            "initialScore": 0,
            "isActive": true,
            "isDeleted": false
          }
        ],
        "history": [
          {
            "gameName": "Покер",
            "finishedAt": 1700000000000,
            "players": [{"playerId": 10, "name": "", "colorHex": "", "avatarResId": 0, "score": 10}]
          }
        ]
      }
    ]
  }
  ```
- В файл выбранной игры попадают поля `games`, её `game_players` (включая `isActive`, `isDeleted`, `customAvatarUri`) и её `history`; legacy-поля `HistoryPlayer` сохраняются. Идентификаторы внутри файла — только локальные ссылки: при импорте игроки и записи истории привязываются к новым id игры.
- Конфликты: импорт всегда добавляет игры новыми записями с новыми id; существующие игры не перезаписываются и не объединяются. Одинаковые названия и повторный импорт допустимы — получается независимая копия. Дубли id игр, дубли id игроков внутри одной игры, повтор игрока в одной записи истории и ссылка `history.playerId` на отсутствующего в этой игре игрока — ошибка файла.
- Валидация: формат и версия, типы JSON, непустые названия игры/игроков, цвет `#RRGGBB` (у `HistoryPlayer` пустой цвет legacy разрешён), неотрицательные id/даты/`avatarResId`, допустимая схема `customAvatarUri`. Битый, пустой или неподдерживаемый файл — понятное сообщение без изменения БД. Файл с `games: []` даёт сообщение «В файле нет игр». Файл больше 32 МБ отклоняется.
- Импорт выполняется одной транзакцией Room: при любой ошибке частично импортированных данных не остаётся.
- Аватарки: `builtin://avatar_*` и `null` переносятся как есть; `file://` и `content://` сохраняются строкой, но файлы изображений в резервную копию не входят. Если файл или доступ недоступен, показываются инициалы; импорт не падает и не прерывается.
- **Готово, если:** экспорт из меню игры содержит только эту игру, её игроков и историю; файл импортируется обратно без потери состава игроков, счетов и записей истории; импорт атомарный и не требует новых разрешений.

### Итерация 13 — Импорт истории игры из CSV (реализовано)
- В `HistoryScreen` — действие «Импорт» (SAF `OpenDocument`, MIME `text/csv`, `text/plain`, `application/octet-stream`, `*/*`) для выбранной игры. Файл читается целиком (лимит 32 МБ), BOM в начале допускается и снимается; дата — локальная, в формате `dd.MM.yyyy HH:mm`, как при экспорте.
- Формат: обязательный заголовок `Дата,Игра,Участник,Счёт`, одна строка на участника, экранирование по RFC 4180 (запятая, кавычки, CR/LF внутри кавычек, удвоенные кавычки). Принимаются переводы строк CRLF, LF и CR, пустые строки игнорируются. Пустой файл, файл без строк данных, неверный заголовок и структурно повреждённый CSV (например, незакрытая кавычка) отклоняются с понятным сообщением, база не изменяется.
- Строки с другим значением «Игра», неверной датой, неверным числом полей или неверным счётом пропускаются со счётчиком. Пустые «Участник» и «Счёт» — строка записи без участников; пустой «Участник» при непустом «Счёте» — невалидная строка.
- Корректные строки группируются в одну запись истории, если идут подряд и совпадают по дате и названию игры (после пропуска невалидных строк). Из-за точности даты до минуты записи одной игры за одну минуту могут слиться в одну — это ожидаемое поведение. Запись без участников сохраняется с пустым списком, если в группе нет строк участников.
- Игрок сопоставляется по точному имени со всеми игроками этой игры, включая мягко удалённых: при единственном совпадении в снимок пишется `playerId`, иначе сохраняется legacy-запись с именем. Новые игроки не создаются, состав игры и текущие счета не изменяются. Повтор игрока с тем же `playerId` в одной записи — конфликт: строка пропускается.
- Импорт всегда добавляет новые записи истории; существующие записи не изменяются и не объединяются, повторный импорт создаёт копии. Все корректные записи вставляются одной транзакцией Room: при ошибке частично импортированных данных не остаётся.
- После импорта показывается количество импортированных записей и пропущенных строк; если корректных строк нет — понятное сообщение и отсутствие изменений в БД. `AndroidManifest.xml` и `file_paths.xml` не изменяются, новые разрешения не добавляются.
- **Готово, если:** CSV, полученный пересылкой истории этой игры, импортируется и отображается в истории; некорректные строки пропускаются с понятным сообщением; активные счета и состав игры не изменяются.

### Итерация 14 — Полировка и приёмка (реализовано)
- Проверка всех критериев приёмки.
- Проверка в авиарежиме.
- Проверка времени запуска ≤ 2 с (cold start на Redmi Note 8T).
- Проверка отсутствия сетевых разрешений в `AndroidManifest.xml` (нет `INTERNET`).
- Сборка debug APK, установка на устройство.
- **Проверка:** debug APK 1.2.8 (versionCode 11) собран и установлен на Pixel 7 (Android 17) и на целевом Redmi Note 8T (Android 11 / MIUI 12.5, serial 13c208c0). Cold start на Redmi Note 8T — 630–642 мс (5 замеров, `am start -W`, экран включён); на Pixel 7 — 0,51–0,61 с. На Redmi Note 8T пройдены критерии приёмки и smoke: запуск, создание/открытие игры, удержание экрана (`KEEP_SCREEN_ON`), выбор аватарки из сохранённых рисунков, импорт/экспорт JSON, экспорт/импорт CSV, авиарежим. Крашей в logcat нет, новых разрешений нет, существующие игры/история/настройки не изменились, временные данные удалены.
- **Готово, если:** все критерии приёмки выполнены, состав игроков хранится в игре, удаление из диалога убирает игрока только из текущей игры, лимит 15 соблюдается, «Завершить игру» создаёт запись истории без сброса счетов и возвращает на список игр.

---

## 5. Замечания по реализации под MIUI / Android 11

- **Разрешения:** в манифесте `android.permission.INTERNET` **отсутствует**; никаких `READ/WRITE_EXTERNAL_STORAGE`. Для «Сохранённых рисунков» используется SAF `OpenDocument` только для импорта с немедленным копированием в app storage; импорт истории из CSV также использует SAF `OpenDocument`; Photo Picker/PickVisualMedia и камера не используются, новые разрешения не добавляются.
- **Удержание экрана:** для итерации 9 используется только `FLAG_KEEP_SCREEN_ON` на `ScoreCounterScreen`; `WRITE_SETTINGS` не запрашивается, системный `SCREEN_OFF_TIMEOUT` не изменяется, новые разрешения и записи в манифесте не появляются.
- **Process death:** ViewModel'и восстанавливают состояние из Room/DataStore при пересоздании; `SavedStateHandle` не обязателен, т.к. всё уже в БД. `query` поиска можно сохранять в `SavedStateHandle`.
- **Батарея:** нет `WakeLock`, нет `AlarmManager`, нет `ForegroundService`.
- **Память:** `LazyColumn` с ключами (`key = { it.id }`), без вложенных тяжёлых `Canvas` в списке (цветовой круг — только в диалоге).
- **Анимации:** встроенная анимация `AlertDialog`; свайп-карточки на `GameListScreen` анимируют смещение через `animate()` (180 мс). Без `AnimatedVisibility`, `AnimatedContent`, `Crossfade`, `SharedTransition`.
- **Шрифты:** системные, без кастомных `FontFamily` (экономия памяти).
- **Темы:** `dynamicColor = false` (Material3 baseline), поддержка `isSystemInDarkTheme()`.

---

## 6. Зафиксированные решения

1. **Состав игроков принадлежит игре.** Глобального пула профилей нет; `player_profiles` отсутствует; игрок = строка `game_players` с `gameId`.
2. **Единый `PlayerEditDialog`** для создания и редактирования; кнопка «Удалить» доступна в режиме Edit и удаляет игрока из текущей игры.
3. **История:** запись создаётся двумя кнопками — «Сбросить счётчики» (`↻`, снимок + сброс, остаёмся на экране) и «Завершить игру» (`🏁`, снимок без сброса, возврат на `games`).
4. **Повторный вход на `setup`** для активной игры (`startedAt != null`) — кнопка «Продолжить», счета не сбрасываются. После её завершения (`startedAt = NULL`) — кнопка «Начать», и старт новой сессии сбрасывает счета к `games.initialScore`.
5. **Кастомные аватарки** — выбор из «Сохранённых рисунков»: кнопка «Выбрать рисунок» открывает внутренний пикер, импорт через SAF копирует изображение в app storage, новые разрешения не добавляются; выбранный рисунок хранится в `customAvatarUri`, при `null` показываются инициалы.
6. **`initialScore`:** DataStore — дефолт поля на setup новой игры; `games.initialScore` — сохранённое стартовое значение конкретной игры, источник для сброса и новых участников. Сброс читает `games.initialScore`.
7. **Навигация со счёта:** «Назад» и системный back возвращают в меню этой игры (`setup/{gameId}`), а не в список игр; «Завершить игру» ведёт на `games`.
8. **Имена:** для пустых полей имени игрока и названия игры клавиатура открывается в верхнем регистре; после ввода первого символа переключается в обычный регистр.
9. **`stepSize` — по-игровой:** меняется и показывается на setup конкретной игры, хранится в `games.stepSize`; DataStore `step_size` — только значение по умолчанию для игры, у которой шаг ещё не сохраняли. Отдельного экрана настроек нет и не планируется.
