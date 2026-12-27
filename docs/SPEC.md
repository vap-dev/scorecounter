# SPEC.md — Score Counter

**Версия:** 1.2  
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
- **Анимации — минимальные:** только `AnimatedVisibility` для появления/исчезновения диалогов и `animateItemPlacement` в списке (опционально). Без сложных `AnimatedContent`, `SharedTransition` и т.п.
- **Scoped Storage (API 30):** кастомные аватарки в этой версии **не загружаются** (`customAvatarUri` — поле-заглушка). Если в будущем понадобится — использовать `ActivityResultContracts.PickVisualMedia` (Photo Picker), который на API 30 не требует `READ_EXTERNAL_STORAGE` и возвращает `content://` URI, пригодный для хранения в Room. Никаких `File`-путей и `WRITE_EXTERNAL_STORAGE`.
- **Сохранение после каждого действия:** каждое изменение счёта/игрока пишется в Room в `viewModelScope.launch` (Room сам диспатчит на IO). Никаких «отложенных» сохранений.
- **Лимит 15 игроков** проверяется в ViewModel до добавления.
- **Состав игроков принадлежит игре:** глобального пула профилей нет; игрок = строка `game_players` с `gameId`.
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
  ▲                                                        │
  │                                                        ├──► history/{gameId}
  │                                                        │        │
  │                                                        │        └──► history/detail/{historyId}
  │                                                        │
  │                                                        └──► settings
  │
  └────────────────── «Завершить игру» / системный back
```

Маршруты (String):
| Маршрут | Экран | Аргументы |
|---|---|---|
| `games` | `GameListScreen` | — |
| `setup/{gameId}` | `GameSetupScreen` | `gameId: Long` |
| `counter/{gameId}` | `ScoreCounterScreen` | `gameId: Long` |
| `history/{gameId}` | `HistoryScreen` | `gameId: Long` |
| `history/detail/{historyId}` | `HistoryDetailScreen` | `historyId: Long` |
| `settings` | `SettingsScreen` | — |

Диалоги (`PlayerEditDialog`, `ScoreInputDialog`) — **не маршруты**, а состояние внутри экрана (`remember { mutableStateOf<DialogState?> }`).

### 2.2. Описание экранов

#### 2.2.1. `GameListScreen` (стартовый)
- **ViewModel:** `GameListViewModel` → `StateFlow<GameListUiState>`.
- **UiState:** `Loading` | `Empty` | `Content(games: List<GameSummary>)`.
- **Поведение:**
  - Если список пуст → по центру кнопка «Создать игру».
  - Если есть игры → `LazyColumn` карточек (название, дата последней игры, кол-во игроков). Сверху/снизу FAB «Новая игра».
  - Тап по игре → `setup/{gameId}`.
  - Долгое нажатие + сдвиг карточки влево открывает справа красную кнопку удаления. Нажатие на кнопку → подтверждение → удаление игры (игроки и история удаляются каскадно). Свайп вправо или тап по другой карточке закрывает кнопку. Без долгого нажатия тап по карточке по-прежнему открывает игру.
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
  - Заголовок — название игры.
  - `LazyColumn` — **состав игроков этой игры** (`game_players`). Каждая строка: аватар, имя и `Switch` участия (`isActive`). Тап по строке → `PlayerEditDialog` (Edit) с кнопкой «Удалить». Текущий счёт в настройке **не показывается**: он появляется только на экране счёта после старта.
  - Кнопка «Добавить участника» → `PlayerEditDialog` (Create). При сохранении:
    - проверка лимита: `count(gameId) >= 15` → `Snackbar` «Максимум 15 участников», диалог не сохраняется;
    - иначе создаётся строка `game_players` c `score = initialScore`, `initialScore = initialScore` (текущее значение поля) и `isActive = true`.
  - `Switch` строки меняет `game_players.isActive`. Выключенный игрок остаётся в составе игры и настройке, но не показывается на экране счёта и не попадает в снимок истории.
  - Поля `initialScore` (по умолчанию из DataStore) и `stepSize` (по умолчанию из DataStore) — `OutlinedTextField` с числовым вводом + кнопки −/+.
    - `initialScore` применяется к **новым** добавляемым игрокам. Изменение поля не переписывает `initialScore` уже добавленных игроков (для них значение зафиксировано при добавлении). При нажатии «Начать/Продолжить» значение сохраняется в DataStore, чтобы новые участники, добавленные на экране счёта, тоже получали его.
    - `stepSize` — глобальный, пишется в DataStore (как и в `SettingsScreen`).
  - Кнопка внизу:
    - нет активных игроков (`players.none { it.isActive }`) → disabled, подпись «Начать».
    - `!started` → «Начать»: `GameRepository.markStarted(gameId)` (ставит `startedAt` + `lastPlayedAt`), переход на `counter/{gameId}`.
    - `started` → «Продолжить»: `GameRepository.touchLastPlayed(gameId)`, переход на `counter/{gameId}` без пересоздания.
  - Системный back → `games`.

#### 2.2.3. `ScoreCounterScreen`
- **ViewModel:** `ScoreCounterViewModel(gameId)`.
- **UiState:** `Content(gameName, players: List<PlayerUi>, query: String, dialog: DialogState?)`.
- **TopAppBar:**
  - `title = gameName`
  - actions: `+` (открывает `PlayerEditDialog` в режиме Create), `↻` (сброс), `🏁` (Завершить игру), `History` (иконка часов/списка), `⋮` (меню → «Настройки»).
- **Состав:** на экран попадают только активные игроки (`isActive = true`).
- **Адаптивность** (по числу активных игроков):
  - **1 игрок:** `Column` на весь экран, фон = `colorHex` игрока, счёт `displayLarge` (≈ 72 sp), кнопки `−`/`+` размером ≥ 72.dp. Шапка: аватар + имя (тап → `PlayerEditDialog` Edit).
  - **2 игрока:** `Column` из двух карточек стопкой, весом 1 каждая, фон = цвет игрока. В каждой: шапка (аватар, имя), счёт `displayMedium`, кнопки `−`/`+` ≥ 72.dp.
  - **3–15 игроков:** `LazyColumn`. Сверху `OutlinedTextField` «Search players…» (фильтр по имени, case-insensitive). Строка: аватар (тап → `PlayerEditDialog` Edit), имя, `−` (≥48.dp), счёт, `+` (≥48.dp). Фон строки = `colorHex` игрока.
- **Цвет текста/кнопок** на фоне игрока — вычисляется по яркости `colorHex` (`Color.luminance() > 0.5` → тёмный текст, иначе светлый).
- **Действия:**
  - `+`/`−` → `viewModel.changeScore(playerId, +stepSize / -stepSize)` → немедленная запись в Room.
  - Тап по счёту → `ScoreInputDialog` (текущее значение, −/+ на `stepSize`, Save).
  - Тап по аватару/имени → `PlayerEditDialog` (Edit) — тот же диалог, что и при создании, с кнопкой «Удалить».
  - **Удаление игрока** (кнопка в диалоге Edit) → `GamePlayerRepository.removePlayer(playerId)`; игрок исчезает из `game_players`, экран перестраивается (например, 2 → 1 игрок).
  - `↻` «Сбросить счётчики» → **создать снимок истории** (`HistoryEntity` с `playersJson` текущих очков) **и затем** сбросить все `score` к `game_players.initialScore` для каждого игрока (значение, зафиксированное при добавлении; **не** из DataStore). Остаёмся на экране.
  - `🏁` «Завершить игру» → диалог подтверждения «Завершить игру? Текущие очки сохранятся в историю.» → при подтверждении: создать снимок истории, **не** менять счета, перейти на `games` (`popBackStack("games", inclusive = false)`).
  - `+` в TopAppBar → `PlayerEditDialog` (Create) **напрямую**, без промежуточного диалога выбора; лимит 15 проверяется в ViewModel до открытия/сохранения.
  - `History` → `history/{gameId}`.
  - `⋮` → `settings`.
- **Поиск:** `query` хранится в ViewModel (переживает рекомпозицию), фильтрация — в `players.filter { it.name.contains(query, ignoreCase = true) }`.

**Различия кнопок сброса и завершения:**

| Кнопка | История | Счета | Навигация |
|---|---|---|---|
| `↻` Сбросить счётчики | снимок создаётся | → `game_players.initialScore` | остаёмся на `counter` |
| `🏁` Завершить игру | снимок создаётся | не меняются | → `games` |

#### 2.2.4. `HistoryScreen`
- **ViewModel:** `HistoryViewModel(gameId)`.
- **UiState:** `Loading` | `Empty` | `Content(records: List<HistoryRecordUi>)`.
- **Поведение:** `LazyColumn` записей (дата `finishedAt` в формате `dd.MM.yyyy HH:mm`, название игры, краткий список участников). Тап → `history/detail/{historyId}`. Свайп или иконка корзины → подтверждение → удаление.
- **Данные:** `history` WHERE `gameId = :gameId` ORDER BY `finishedAt DESC`.

#### 2.2.5. `HistoryDetailScreen`
- **ViewModel:** `HistoryDetailViewModel(historyId)`.
- **UiState:** `Content(record: HistoryRecordUi)`.
- **Поведение:** заголовок — название игры и дата; список участников с итоговыми очками (имя, цвет, аватар, счёт). Кнопка удаления в TopAppBar.

#### 2.2.6. `SettingsScreen`
- **ViewModel:** `SettingsViewModel`.
- **UiState:** `Content(stepSize: Int, initialScore: Int)`.
- **Поведение:** два `OutlinedTextField` с числовым вводом + кнопки −/+. Изменения сразу пишутся в DataStore. Кнопка «Назад» — системная.

### 2.3. Диалоги

#### `PlayerEditDialog` — единый для Create и Edit

Один Composable, режим определяется наличием `playerId` (или `mode: Create | Edit`).

**Общие элементы:**
- Верхняя строка:
  - `X` — закрыть без сохранения;
  - **кнопка «Удалить» (корзина)** — видима в режиме Edit, скрыта/disabled в режиме Create;
- Горизонтальный `LazyRow` встроенных аватарок (`R.drawable.avatar_*`), центральная иконка — камера (заглушка, `enabled = false`, тултип «Скоро»);
- `OutlinedTextField` имени;
- Цветовой круг (`Canvas` — `drawCircle` с `Brush.sweepGradient` + обработка тапа по углу/радиусу) и сетка 10 фиксированных оттенков (5 светлых, 5 тёмных). На выбранном — галочка.
- Кнопка «Save».

**Поведение:**
- **Create:**
  - Сохранение → проверка лимита 15 (в ViewModel) → `GamePlayerRepository.addPlayer(gameId, name, colorHex, avatarResId, initialScore)`.
  - `initialScore` берётся из поля `GameSetupScreen` (на `ScoreCounterScreen` — из DataStore `initial_score` как дефолт).
- **Edit:**
  - Открывается по тапу на игрока на `GameSetupScreen` и `ScoreCounterScreen`.
  - Сохранение → `GamePlayerRepository.updatePlayer(playerId, name, colorHex, avatarResId)`.
  - **Удалить** → диалог подтверждения «Удалить игрока из игры?» → «Удалить» → `GamePlayerRepository.removePlayer(playerId)`; закрыть `PlayerEditDialog`.

> `AddPlayerDialog` **удалён**. Кнопка `+` в TopAppBar `ScoreCounterScreen` и «Добавить участника» на `GameSetupScreen` открывают `PlayerEditDialog` в режиме Create.

#### `ScoreInputDialog`
- Поле ввода целого числа (`KeyboardType.Number`, допускается `-`).
- Кнопки `−` / `+` меняют значение на `stepSize`.
- «Save» — применяет; `X` — закрывает без изменений.
- Открывается по тапу на счёт.

#### Диалог подтверждения «Завершить игру»
- Текст: «Завершить игру? Текущие очки сохранятся в историю.»
- Кнопки: «Отмена» / «Завершить».
- При подтверждении: `HistoryRepository.snapshot(...)` → `popBackStack("games", inclusive = false)`.

---

## 3. Модель данных и локальное хранилище

### 3.1. Room

**База:** `AppDatabase` (version 4, `exportSchema = false`). Миграции 1→2→3→4 сохраняют данные: в v2 добавляются профили и история, в v3 профили удаляются и добавляется `games.startedAt`, в v4 — `game_players.isActive`.

#### `GameEntity` → `games`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `name` | `String` | обязательное, не пустое |
| `createdAt` | `Long` | epoch millis |
| `lastPlayedAt` | `Long` | epoch millis, обновляется при старте сессии |
| `startedAt` | `Long?` | `null` — сессия ещё не запускалась; заполняется при первом нажатии «Начать» на setup. Используется для различения кнопки «Начать» / «Продолжить» |

#### `GamePlayerEntity` → `game_players` (единственная таблица игроков)
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `gameId` | `Long` FK → `games.id` CASCADE | индекс |
| `name` | `String` | |
| `colorHex` | `String` | `#RRGGBB` |
| `avatarResId` | `Int` | `R.drawable.avatar_*` |
| `customAvatarUri` | `String?` | заглушка, всегда `null` в v1 |
| `score` | `Int` | текущий счёт |
| `initialScore` | `Int` | значение для сброса в этой игре (фиксируется при добавлении игрока) |
| `isActive` | `Boolean` | участие в текущей партии; по умолчанию `true` |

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
    val name: String,
    val colorHex: String,
    val avatarResId: Int,
    val score: Int
)
```

#### DAO (ключевые методы)
- `GameDao`: `observeAll(): Flow<List<GameEntity>>`, `insert(game): Long`, `updateLastPlayed(id, ts)`, `markStarted(id, ts)`, `getById(id): GameEntity?`.
- `GamePlayerDao`: `observeByGame(gameId): Flow<List<GamePlayerEntity>>`, `insert(player): Long`, `updateScore(playerId, score)`, `updatePlayer(playerId, name, colorHex, avatarResId)`, `deleteById(playerId)`, `resetScores(gameId)` (ставит `score = initialScore` для всех строк игры), `countByGame(gameId): Int`, `getByGame(gameId): List<GamePlayerEntity>`.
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

### 3.3. Семантика `initialScore`

| Где | Что значит | Когда используется |
|---|---|---|
| `settings.initialScore` (DataStore) | значение по умолчанию для поля на `GameSetupScreen` | подставляется в `OutlinedTextField` при открытии setup; также дефолт для Create-диалога на `counter` |
| `game_players.initialScore` (Room) | значение, зафиксированное при добавлении конкретного игрока в игру | кнопка `↻` ставит `score = game_players.initialScore` |

Кнопка сброса **никогда** не читает DataStore — только `game_players.initialScore`.

### 3.4. Репозитории

- `GameRepository` — CRUD игр, `createGame(name)`, `observeGames()`, `touchLastPlayed(gameId)`, `markStarted(gameId)`.
- `GamePlayerRepository` — `observePlayers(gameId)`, `observeActivePlayers(gameId)`, `addPlayer(gameId, name, colorHex, avatarResId, initialScore): Long` (создаёт одну строку; `score = initialScore`), `updatePlayer(playerId, name, colorHex, avatarResId)`, `setActive(playerId, isActive)`, `removePlayer(playerId)`, `changeScore(playerId, delta)`, `setScore(playerId, score)`, `resetAll(gameId)` (транзакция: снимок активных + `resetScores(gameId)`), `saveSnapshot(gameId)` (снимок активных без сброса, для завершения), `count(gameId)`.
- `HistoryRepository` — `snapshot(gameId, gameName, players)`, `observeByGame(gameId)`, `delete(id)`, `get(id)`.
- `SettingsRepository` — см. выше.
- `ProfileRepository` — **удалён**.

> **Важно:** `resetAll` выполняется в одной транзакции Room (`database.withTransaction { ... }`): сначала вставка `HistoryEntity`, потом `resetScores(gameId)` по `initialScore` из `game_players`. Аналогично для «Завершить игру»: только вставка `HistoryEntity`, счета не трогаются.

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
- Юнит-тест (или ручная проверка через `Room.inMemoryDatabaseBuilder`) на: создание игры, добавление игрока в игру, изменение счёта, снимок истории, сброс по `game_players.initialScore`.
- **Готово, если:** тесты/проверка проходят, БД создаётся, DataStore читается.

### Итерация 2 — `GameListScreen`
- `GameListViewModel`, `GameListUiState`, `GameListScreen`.
- Диалог создания игры, переход на `setup/{gameId}`.
- **Готово, если:** можно создать игру, она появляется в списке после перезапуска, тап ведёт на setup-заглушку.

### Итерация 3 — `GameSetupScreen`
- `GameSetupViewModel`, экран состава игры (`LazyColumn` `game_players`) + «Добавить участника» → `PlayerEditDialog` (Create); тап по строке → `PlayerEditDialog` (Edit); лимит 15; поля `initialScore`/`stepSize`; кнопка «Начать»/«Продолжить» по `startedAt`.
- Создание `game_players` при добавлении участника (одна строка на игрока); `GameRepository.markStarted(gameId)` при старте; переход на `counter/{gameId}`.
- **Готово, если:** можно добавлять/редактировать/удалять участников игры, задать параметры, начать сессию; лимит 15 соблюдается; данные переживают перезапуск; кнопка переключается «Начать» → «Продолжить» после старта.

### Итерация 4 — `ScoreCounterScreen` (базовый, 3–15 игроков)
- `ScoreCounterViewModel`, `ScoreCounterUiState`.
- `LazyColumn` строк с аватаром, именем, `−`, счётом, `+`; фон строки = цвет игрока; контрастный текст.
- Поле поиска.
- `−`/`+` меняют счёт на `stepSize` и пишут в Room.
- **Готово, если:** счета меняются, сохраняются после перезапуска, поиск фильтрует, 15 игроков не тормозят.

### Итерация 5 — `ScoreCounterScreen` (адаптив 1 и 2 игроков)
- Условный рендер: активных игроков `1` → полноэкранный блок; `2` → две карточки стопкой; иначе — список из итерации 4.
- Кнопки ≥ 72.dp для 1 игрока, ≥ 48.dp для списка.
- **Готово, если:** при 1/2/3+ игроках экран перестраивается корректно, кнопки нужного размера, текст читаем.

### Итерация 6 — `PlayerEditDialog`
- Единый диалог Create/Edit: X, корзина (только в режиме Edit), `LazyRow` аватарок с камерой-заглушкой, TextField имени, цветовой круг Canvas + сетка 10 оттенков с галочкой, Save.
- В режиме Edit: кнопка «Удалить» → подтверждение → `removePlayer(playerId)`; игрок исчезает из `game_players` (глобальных профилей нет).
- **Готово, если:** изменения имени/цвета/аватарки сохраняются и отражаются на экране подсчёта и setup; удаление убирает игрока из текущей игры; лимит 15 соблюдается при создании.

### Итерация 7 — `ScoreInputDialog` + сброс + завершение + `+` в TopAppBar
- Диалог ручного ввода счёта (−/+ на `stepSize`, Save, X).
- Кнопка «Сбросить счётчики» (`↻`): снимок в `history` + `resetAll(gameId)` → счета = `game_players.initialScore`, остаёмся на экране.
- Кнопка «Завершить игру» (`🏁`): диалог подтверждения → снимок в `history` → счета не меняются → возврат на `games`.
- `+` в TopAppBar → `PlayerEditDialog` (Create) напрямую, лимит 15.
- **Готово, если:** ручной ввод работает; сброс создаёт запись истории и обнуляет счета к `game_players.initialScore`; завершение создаёт запись истории, не меняет счета и возвращает на список игр; добавление игрока соблюдает лимит.

### Итерация 8 — `HistoryScreen` + `HistoryDetailScreen`
- `HistoryViewModel`, список записей для игры, удаление, переход к деталям.
- `HistoryDetailViewModel`, детальный просмотр, удаление.
- **Готово, если:** история показывает только записи выбранной игры, детали открываются, удаление работает, JSON-снимок парсится корректно.

### Итерация 9 — `SettingsScreen`
- `SettingsViewModel`, два поля с −/+ и сохранением в DataStore.
- **Готово, если:** изменение `stepSize`/`initialScore` влияет на новые сессии и на кнопки в `ScoreInputDialog`.

### Итерация 10 — Полировка и приёмка
- Проверка всех критериев приёмки.
- Проверка в авиарежиме.
- Проверка времени запуска ≤ 2 с (cold start на Redmi Note 8T).
- Проверка отсутствия сетевых разрешений в `AndroidManifest.xml` (нет `INTERNET`).
- Сборка debug APK, установка на устройство.
- **Готово, если:** все критерии приёмки выполнены, состав игроков хранится в игре, удаление из диалога убирает игрока только из текущей игры, лимит 15 соблюдается, «Завершить игру» создаёт запись истории без сброса счетов и возвращает на список игр.

---

## 5. Замечания по реализации под MIUI / Android 11

- **Разрешения:** в манифесте `android.permission.INTERNET` **отсутствует**; никаких `READ/WRITE_EXTERNAL_STORAGE`. Для кастомных аватарок в будущем — Photo Picker (без разрешений).
- **Process death:** ViewModel'и восстанавливают состояние из Room/DataStore при пересоздании; `SavedStateHandle` не обязателен, т.к. всё уже в БД. `query` поиска можно сохранять в `SavedStateHandle`.
- **Батарея:** нет `WakeLock`, нет `AlarmManager`, нет `ForegroundService`.
- **Память:** `LazyColumn` с ключами (`key = { it.id }`), без вложенных тяжёлых `Canvas` в списке (цветовой круг — только в диалоге).
- **Анимации:** `AnimatedVisibility` для диалогов, `Crossfade` для смены адаптивного layout (по `players.size`), без `AnimatedContent` с большими деревьями.
- **Шрифты:** системные, без кастомных `FontFamily` (экономия памяти).
- **Темы:** `dynamicColor = false` (Material3 baseline), поддержка `isSystemInDarkTheme()`.

---

## 6. Зафиксированные решения

1. **Состав игроков принадлежит игре.** Глобального пула профилей нет; `player_profiles` отсутствует; игрок = строка `game_players` с `gameId`.
2. **Единый `PlayerEditDialog`** для создания и редактирования; кнопка «Удалить» доступна в режиме Edit и удаляет игрока из текущей игры.
3. **История:** запись создаётся двумя кнопками — «Сбросить счётчики» (`↻`, снимок + сброс, остаёмся на экране) и «Завершить игру» (`🏁`, снимок без сброса, возврат на `games`).
4. **Повторный вход на `setup`** для уже начатой игры (`startedAt != null`) — показывает текущий состав игры, кнопка «Начать» превращается в «Продолжить».
5. **Кастомные аватарки** — не реализуются в v1; `customAvatarUri` зарезервировано, иконка камеры `enabled = false`.
6. **`initialScore`:** DataStore — дефолт поля на setup; `game_players.initialScore` — фактическое значение для сброса конкретного игрока. Сброс читает только `game_players.initialScore`.
