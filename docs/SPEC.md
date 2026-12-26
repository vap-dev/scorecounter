# SPEC.md — Score Counter

**Версия:** 1.1  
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
- **Время запуска ≤ 2 с:** БД открывается лениво (`Room.databaseBuilder`), DataStore читается через `Flow`, первый экран показывает `Loading` placeholder, пока грузятся игры.

### 1.3. Ручной DI (`AppContainer`)
```kotlin
class AppContainer(context: Context) {
    val database: AppDatabase by lazy { Room.databaseBuilder(...).build() }
    val gameRepository: GameRepository by lazy { GameRepository(database.gameDao(), database.gamePlayerDao()) }
    val profileRepository: ProfileRepository by lazy { ProfileRepository(database.playerProfileDao()) }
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

Диалоги (`PlayerEditDialog`, `ScoreInputDialog`, `AddPlayerDialog`) — **не маршруты**, а состояние внутри экрана (`remember { mutableStateOf<DialogState?> }`).

### 2.2. Описание экранов

#### 2.2.1. `GameListScreen` (стартовый)
- **ViewModel:** `GameListViewModel` → `StateFlow<GameListUiState>`.
- **UiState:** `Loading` | `Empty` | `Content(games: List<GameSummary>)`.
- **Поведение:**
  - Если список пуст → по центру кнопка «Создать игру».
  - Если есть игры → `LazyColumn` карточек (название, дата последней игры, кол-во игроков). Сверху/снизу FAB «Новая игра».
  - Тап по игре → `setup/{gameId}`.
  - «Создать игру» / «Новая игра» → диалог ввода названия (TextField, кнопки «Отмена» / «Создать»). После создания — сразу `setup/{newGameId}`.
- **Данные:** `games` отсортированы по `lastPlayedAt DESC`.

#### 2.2.2. `GameSetupScreen`
- **ViewModel:** `GameSetupViewModel(gameId)`.
- **UiState:** `Content(gameName, profiles: List<ProfileItem>, selectedIds: Set<Long>, initialScore: Int, stepSize: Int, error: String?)`.
- **Поведение:**
  - Заголовок — название игры.
  - `LazyColumn` профилей из `player_profiles` с `Checkbox`. Уже выбранные — отмечены.
  - Кнопка «Добавить нового участника» → диалог ввода имени + выбор цвета/аватарки (упрощённый `PlayerEditDialog` в режиме создания). Новый профиль сохраняется в `player_profiles` и сразу отмечается.
  - При попытке выбрать 16-го — `Snackbar` «Максимум 15 участников», чекбокс не переключается.
  - Поля `initialScore` (по умолчанию из DataStore) и `stepSize` (по умолчанию из DataStore) — `OutlinedTextField` с числовым вводом + кнопки −/+.
  - «Начать» → создаёт `game_players` для выбранных профилей (с `score = initialScore`, `initialScore` из поля), обновляет `games.lastPlayedAt`, переход на `counter/{gameId}`.
  - Если `game_players` для этой игры уже существуют (возврат на setup после начала) — показать их и дать возможность продолжить (переход на `counter`) без пересоздания. Кнопка «Начать» превращается в «Продолжить».

#### 2.2.3. `ScoreCounterScreen`
- **ViewModel:** `ScoreCounterViewModel(gameId)`.
- **UiState:** `Content(gameName, players: List<PlayerUi>, query: String, dialog: DialogState?)`.
- **TopAppBar:**
  - `title = gameName`
  - actions: `+` (AddPlayerDialog), `↻` (сброс), `🏁` (Завершить игру), `History` (иконка часов/списка), `⋮` (меню → «Настройки»).
- **Адаптивность** (по `players.size`):
  - **1 игрок:** `Column` на весь экран, фон = `colorHex` игрока, счёт `displayLarge` (≈ 72 sp), кнопки `−`/`+` размером ≥ 72.dp. Шапка: аватар + имя (тап → `PlayerEditDialog`).
  - **2 игрока:** `Row` из двух `Column` весом 1 каждый, фон = цвет игрока. В каждом: шапка (аватар, имя), счёт `displayMedium`, кнопки `−`/`+` ≥ 72.dp.
  - **3–15 игроков:** `LazyColumn`. Сверху `OutlinedTextField` «Search players…» (фильтр по имени, case-insensitive). Строка: аватар (тап → диалог), имя, `−` (≥48.dp), счёт, `+` (≥48.dp). Фон строки = `colorHex` игрока.
- **Цвет текста/кнопок** на фоне игрока — вычисляется по яркости `colorHex` (`Color.luminance() > 0.5` → тёмный текст, иначе светлый).
- **Действия:**
  - `+`/`−` → `viewModel.changeScore(playerId, +stepSize / -stepSize)` → немедленная запись в Room.
  - Тап по счёту → `ScoreInputDialog` (текущее значение, −/+ на `stepSize`, Save).
  - Тап по аватару/имени → `PlayerEditDialog`.
  - `↻` «Сбросить счётчики» → **создать снимок истории** (`HistoryEntity` с `playersJson` текущих очков) **и затем** сбросить все `score = initialScore` (значение берётся из `game_players.initialScore`, **не** из DataStore). Остаёмся на экране.
  - `🏁` «Завершить игру» → диалог подтверждения «Завершить игру? Текущие очки сохранятся в историю.» → при подтверждении: создать снимок истории, **не** менять счета, перейти на `games` (`popBackStack("games", inclusive = false)`).
  - `+` в TopAppBar → `AddPlayerDialog` (выбор из профилей или создание нового; лимит 15).
  - `History` → `history/{gameId}`.
  - `⋮` → `settings`.
- **Поиск:** `query` хранится в ViewModel (переживает рекомпозицию), фильтрация — в `players.filter { it.name.contains(query, ignoreCase = true) }`.

**Различия кнопок сброса и завершения:**

| Кнопка | История | Счета | Навигация |
|---|---|---|---|
| `↻` Сбросить счётчики | снимок создаётся | → `initialScore` (из `game_players`) | остаёмся на `counter` |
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

#### `PlayerEditDialog` (режим Edit / Create)
- **Edit:** открывается по тапу на аватар/имя. Содержит:
  - Верхняя строка: `X` (закрыть без сохранения), корзина (удалить из текущей игры; профиль в `player_profiles` **не** удаляется).
  - Горизонтальный `LazyRow` встроенных аватарок (`R.drawable.avatar_*`), центральная иконка — камера (заглушка, `enabled = false`, тултип «Скоро»).
  - `OutlinedTextField` имени.
  - Цветовой круг (`Canvas` — `drawCircle` с `Brush.sweepGradient` + обработка тапа по углу/радиусу) и сетка 10 фиксированных оттенков (5 светлых, 5 тёмных). На выбранном — галочка.
  - Кнопка «Save» — обновляет `game_players` (имя, цвет, аватар) и, если профиль существует, `player_profiles`.
- **Create:** то же, но без корзины; при сохранении создаёт `player_profiles` и `game_players` (с проверкой лимита 15).

#### `ScoreInputDialog`
- Поле ввода целого числа (`KeyboardType.Number`, допускается `-`).
- Кнопки `−` / `+` меняют значение на `stepSize`.
- «Save» — применяет; `X` — закрывает без изменений.
- Открывается по тапу на счёт.

#### `AddPlayerDialog`
- Список профилей из `player_profiles` с чекбоксами (можно выбрать несколько) + кнопка «Новый игрок» (открывает `PlayerEditDialog` в режиме Create).
- «Добавить» — создаёт `game_players` для выбранных, проверяя лимит 15.

#### Диалог подтверждения «Завершить игру»
- Текст: «Завершить игру? Текущие очки сохранятся в историю.»
- Кнопки: «Отмена» / «Завершить».
- При подтверждении: `HistoryRepository.snapshot(...)` → `popBackStack("games", inclusive = false)`.

---

## 3. Модель данных и локальное хранилище

### 3.1. Room

**База:** `AppDatabase` (version 1, `exportSchema = false`).

#### `GameEntity` → `games`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `name` | `String` | обязательное, не пустое |
| `createdAt` | `Long` | epoch millis |
| `lastPlayedAt` | `Long` | epoch millis, обновляется при старте сессии |

#### `PlayerProfileEntity` → `player_profiles`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `name` | `String` | |
| `colorHex` | `String` | `#RRGGBB` |
| `avatarResId` | `Int` | `R.drawable.avatar_*` |
| `customAvatarUri` | `String?` | заглушка, всегда `null` в v1 |

#### `GamePlayerEntity` → `game_players`
| Поле | Тип | Примечание |
|---|---|---|
| `id` | `Long` PK autoGenerate | |
| `gameId` | `Long` FK → `games.id` CASCADE | индекс |
| `profileId` | `Long?` | ссылка на профиль (nullable, если профиль удалён) |
| `name` | `String` | денормализация |
| `colorHex` | `String` | денормализация |
| `avatarResId` | `Int` | денормализация |
| `customAvatarUri` | `String?` | |
| `score` | `Int` | текущий счёт |
| `initialScore` | `Int` | фактическое значение для сброса в этой игре |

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
- `GameDao`: `observeAll(): Flow<List<GameEntity>>`, `insert(game): Long`, `updateLastPlayed(id, ts)`, `getById(id): GameEntity?`.
- `PlayerProfileDao`: `observeAll(): Flow<List<PlayerProfileEntity>>`, `insert(profile): Long`, `update(profile)`, `getById(id)`.
- `GamePlayerDao`: `observeByGame(gameId): Flow<List<GamePlayerEntity>>`, `insertAll(list)`, `updateScore(playerId, score)`, `updatePlayer(playerId, name, colorHex, avatarResId)`, `deleteById(playerId)`, `resetScores(gameId, initialScore)`, `countByGame(gameId): Int`, `getByGame(gameId): List<GamePlayerEntity>`.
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
| `settings.initialScore` (DataStore) | значение по умолчанию для поля на `setup` | подставляется в `OutlinedTextField` при открытии `GameSetupScreen` |
| `game_players.initialScore` (Room) | фактическое значение для конкретной игры | кнопка «Сбросить счётчики» возвращает счёт именно к нему |

Кнопка сброса **никогда** не читает DataStore — только `game_players.initialScore`.

### 3.4. Репозитории

- `GameRepository` — CRUD игр, `createGame(name)`, `observeGames()`, `touchLastPlayed(gameId)`.
- `ProfileRepository` — CRUD профилей, `observeProfiles()`, `createProfile(...)`.
- `GamePlayerRepository` — `observePlayers(gameId)`, `addPlayers(gameId, profiles, initialScore)`, `changeScore(playerId, delta)`, `setScore(playerId, score)`, `updatePlayer(...)`, `removePlayer(playerId)`, `resetAll(gameId)`, `count(gameId)`.
- `HistoryRepository` — `snapshot(gameId, gameName, players)`, `observeByGame(gameId)`, `delete(id)`, `get(id)`.
- `SettingsRepository` — см. выше.

> **Важно:** `resetAll` выполняется в одной транзакции Room (`database.withTransaction { ... }`): сначала вставка `HistoryEntity`, потом `resetScores` по `initialScore` из `game_players`. Аналогично для «Завершить игру»: только вставка `HistoryEntity`, счета не трогаются.

---

## 4. Пошаговый план реализации (по одному экрану за итерацию)

### Итерация 0 — Каркас проекта
- Gradle-модуль `app`, `compileSdk 34`, `minSdk 26`, `targetSdk 34`.
- Зависимости: Compose BOM, Material3, Navigation Compose, Lifecycle ViewModel Compose, Room (runtime, ktx, compiler через KSP), DataStore Preferences, kotlinx.serialization.
- `Application` + `AppContainer`.
- `MainActivity` с `NavHost` и пустым `GameListScreen`-заглушкой.
- **Готово, если:** debug APK собирается и запускается на Redmi Note 8T, показывает пустой экран.

### Итерация 1 — Слой данных
- Все Entity, DAO, `AppDatabase`, `SettingsRepository`, репозитории.
- Юнит-тест (или ручная проверка через `Room.inMemoryDatabaseBuilder`) на: создание игры, добавление профилей, изменение счёта, снимок истории, сброс.
- **Готово, если:** тесты/проверка проходят, БД создаётся, DataStore читается.

### Итерация 2 — `GameListScreen`
- `GameListViewModel`, `GameListUiState`, `GameListScreen`.
- Диалог создания игры, переход на `setup/{gameId}`.
- **Готово, если:** можно создать игру, она появляется в списке после перезапуска, тап ведёт на setup-заглушку.

### Итерация 3 — `GameSetupScreen`
- `GameSetupViewModel`, экран выбора профилей, чекбоксы, лимит 15, поля `initialScore`/`stepSize`, кнопка «Начать»/«Продолжить».
- Создание `game_players`, переход на `counter/{gameId}`.
- **Готово, если:** можно выбрать участников (включая новых), задать параметры, начать сессию; лимит 15 соблюдается; данные переживают перезапуск.

### Итерация 4 — `ScoreCounterScreen` (базовый, 3–15 игроков)
- `ScoreCounterViewModel`, `ScoreCounterUiState`.
- `LazyColumn` строк с аватаром, именем, `−`, счётом, `+`; фон строки = цвет игрока; контрастный текст.
- Поле поиска.
- `−`/`+` меняют счёт на `stepSize` и пишут в Room.
- **Готово, если:** счета меняются, сохраняются после перезапуска, поиск фильтрует, 15 игроков не тормозят.

### Итерация 5 — `ScoreCounterScreen` (адаптив 1 и 2 игроков)
- Условный рендер: `players.size == 1` → полноэкранный блок; `== 2` → два вертикальных блока; иначе — список из итерации 4.
- Кнопки ≥ 72.dp для 1 игрока, ≥ 48.dp для списка.
- **Готово, если:** при 1/2/3+ игроках экран перестраивается корректно, кнопки нужного размера, текст читаем.

### Итерация 6 — `PlayerEditDialog`
- Диалог редактирования: X, корзина, `LazyRow` аватарок с камерой-заглушкой, TextField имени, цветовой круг Canvas + сетка 10 оттенков с галочкой, Save.
- Удаление игрока из игры (профиль остаётся).
- **Готово, если:** изменения имени/цвета/аватарки сохраняются и отражаются на экране подсчёта; удаление убирает игрока из игры, но не из профилей.

### Итерация 7 — `ScoreInputDialog` + сброс + завершение + `AddPlayerDialog`
- Диалог ручного ввода счёта (−/+ на `stepSize`, Save, X).
- Кнопка «Сбросить счётчики» (`↻`): снимок в `history` + `resetAll(gameId)` → счета = `game_players.initialScore`, остаёмся на экране.
- Кнопка «Завершить игру» (`🏁`): диалог подтверждения → снимок в `history` → счета не меняются → возврат на `games`.
- `AddPlayerDialog` с выбором профилей и созданием нового, лимит 15.
- **Готово, если:** ручной ввод работает; сброс создаёт запись истории и обнуляет счета в `game_players.initialScore`; завершение создаёт запись истории, не меняет счета и возвращает на список игр; добавление игрока соблюдает лимит.

### Итерация 8 — `HistoryScreen` + `HistoryDetailScreen`
- `HistoryViewModel`, список записей для игры, удаление, переход к деталям.
- `HistoryDetailViewModel`, детальный просмотр, удаление.
- **Готово, если:** история показывает только записи выбранной игры, детали открываются, удаление работает, JSON-снимок парсится корректно.

### Итерация 9 — `SettingsScreen`
- `SettingsViewModel`, два поля с −/+ и сохранением в DataStore.
- **Готово, если:** изменение `stepSize`/`initialScore` влияет на новые сессии и на кнопки в `ScoreInputDialog`.

### Итерация 10 — Полировка и приёмка
- Проверка всех критериев приёмки из ТЗ (раздел 8).
- Проверка в авиарежиме.
- Проверка времени запуска ≤ 2 с (cold start на Redmi Note 8T).
- Проверка отсутствия сетевых разрешений в `AndroidManifest.xml` (нет `INTERNET`).
- Сборка debug APK, установка на устройство.
- **Готово, если:** все 10 критериев приёмки выполнены + «Завершить игру» создаёт запись истории, не меняет счета, возвращает на список игр.

---

## 5. Замечания по реализации под MIUI / Android 11

- **Разрешения:** в манифесте только `android.permission.INTERNET` **отсутствует**; никаких `READ/WRITE_EXTERNAL_STORAGE`. Для кастомных аватарок в будущем — Photo Picker (без разрешений).
- **Process death:** ViewModel'и восстанавливают состояние из Room/DataStore при пересоздании; `SavedStateHandle` не обязателен, т.к. всё уже в БД. `query` поиска можно сохранять в `SavedStateHandle`.
- **Батарея:** нет `WakeLock`, нет `AlarmManager`, нет `ForegroundService`.
- **Память:** `LazyColumn` с ключами (`key = { it.id }`), без вложенных тяжёлых `Canvas` в списке (цветовой круг — только в диалоге).
- **Анимации:** `AnimatedVisibility` для диалогов, `Crossfade` для смены адаптивного layout (по `players.size`), без `AnimatedContent` с большими деревьями.
- **Шрифты:** системные, без кастомных `FontFamily` (экономия памяти).
- **Темы:** `dynamicColor = false` (Material3 baseline), поддержка `isSystemInDarkTheme()`.

---

## 6. Зафиксированные решения

1. **История:** запись создаётся двумя кнопками — «Сбросить счётчики» (`↻`, снимок + сброс, остаёмся на экране) и «Завершить игру» (`🏁`, снимок без сброса, возврат на `games`).
2. **Повторный вход на `setup`** для уже начатой игры — разрешён; показывает текущих `game_players`, кнопка «Начать» превращается в «Продолжить» (переход на `counter` без пересоздания).
3. **Кастомные аватарки** — не реализуются в v1; поле `customAvatarUri` зарезервировано, иконка камеры — `enabled = false`.
4. **`initialScore`:** два разных значения — DataStore (default для поля на `setup`) и `game_players.initialScore` (фактическое для сброса). Сброс читает только `game_players.initialScore`.
