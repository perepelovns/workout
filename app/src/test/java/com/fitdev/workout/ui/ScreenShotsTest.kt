package com.fitdev.workout.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.fitdev.workout.TrackerApp
import com.fitdev.workout.data.Gender
import com.fitdev.workout.data.ProgramDay
import com.fitdev.workout.data.TrackerRepository
import com.fitdev.workout.ui.theme.ExampleTheme
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Скриншоты экранов из реальной верстки TrackerApp — без эмулятора:
 * Robolectric рендерит Compose на JVM, TrackerRepository — настоящий, на SharedPreferences.
 *
 * Состояние «демо-недели»: профиль заполнен, дни 1–6 пройдены (тренировки записаны,
 * отдыхи засчитаны), сегодня — день 7. Благодаря этому на экранах видны серия, уровни,
 * рекорды и открытые достижения, а не пустые нули.
 *
 * Два обходаpecулики Robolectric:
 * 1. captureToImage в Compose 1.10 ждёт реального перерисованного кадра окна, которого
 *    на JVM не бывает —instead скриншот снимается вручную: measure/layout/draw(Canvas).
 * 2. AlertDialog — отдельное окно, в семантическом дереве теста оно невидимо;
 *    экран тренировки в GIF открывается напрямую (WorkoutScreen с теми же параметрами).
 *
 * Тесты выполняются только с -PcaptureScreenshots=true (иначе пропускаются через assume).
 * Результат: PNG-скриншоты и кадры gif-workout, gif-profile в app/build/test-screenshots —
 * из них потом собирается GIF через ImageMagick.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w384dp-h854dp-560dpi")
class ScreenShotsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val outDir = File("build/test-screenshots")

    /** Правило разрешает setContent ровно один раз: сцены переключаются снапшот-состоянием. */
    private sealed interface Scene {
        data class App(val repo: TrackerRepository) : Scene
        data class Workout(val repo: TrackerRepository) : Scene
    }

    private val scene = mutableStateOf<Scene?>(null)
    private var contentSet = false

    @Before
    fun gate() {
        assumeTrue(
            "Скриншоты снимаются только с -PcaptureScreenshots=true",
            System.getProperty("captureScreenshots") == "true"
        )
    }

    // ---------- Отдельные скриншоты для README ----------

    @Test
    fun captureHome() {
        val repo = seedRepository()
        startApp(repo)
        capture("home")
    }

    @Test
    fun captureWorkout() {
        val repo = seedRepository()
        startApp(repo)
        openWorkout(repo)
        capture("workout")
    }

    @Test
    fun captureProfile() {
        val repo = seedRepository()
        startApp(repo)
        openProfile(repo)
        capture("profile")
    }

    @Test
    fun captureAchievements() {
        val repo = seedRepository()
        startApp(repo)
        openProfile(repo)
        // Якорь — вторая строка списка: заголовок секции и сами строки попадают в кадр
        composeRule.onNodeWithText("Гнев Астартес", substring = true).performScrollTo()
        composeRule.waitForIdle()
        capture("achievements")
    }

    @Test
    fun captureThemeEditor() {
        val repo = seedRepository()
        startApp(repo)
        openProfile(repo)
        composeRule.onNodeWithText("Настроить цвета и прозрачность")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        capture("theme")
    }

    @Test
    fun captureProgramEditor() {
        val repo = seedRepository()
        startApp(repo)
        openProfile(repo)
        composeRule.onNodeWithText("Править программу").performScrollTo().performClick()
        composeRule.waitForIdle()
        capture("program")
    }

    // ---------- Кадры для GIF-сценариев ----------

    /** ТРЕНЯ: главная → экран тренировки → подходы → завершение → главная с отметкой. */
    @Test
    fun gifWorkoutFrames() {
        val repo = seedRepository()
        startApp(repo)
        val dir = File(outDir, "gif-workout")
        var n = 0
        fun frame(tag: String) {
            n++
            capture("%02d-%s".format(n, tag), dir)
        }

        frame("home")
        openWorkout(repo)
        frame("set-1")
        composeRule.onNodeWithText("Готово").performClick()
        composeRule.waitForIdle()
        frame("set-2")
        composeRule.onNodeWithText("Готово").performClick()
        composeRule.waitForIdle()
        frame("set-3")
        composeRule.onNodeWithText("Готово").performClick()
        composeRule.waitForIdle()
        if (nodeCount("Тренировка закончена", substring = true) > 0) frame("finished")
        // TrackerApp сам возвращает на главную через LaunchedEffect — ждём этот кадр
        composeRule.waitUntil(timeoutMillis = 5000) { nodeCount("Уровень", substring = true) > 0 }
        frame("home-done")
    }

    /** ПРОФИЛЬ: главная → профиль → прокрутка секций до конца. */
    @Test
    fun gifProfileFrames() {
        val repo = seedRepository()
        startApp(repo)
        val dir = File(outDir, "gif-profile")
        var n = 0
        fun frame(tag: String) {
            n++
            capture("%02d-%s".format(n, tag), dir)
        }

        frame("home")
        openProfile(repo)
        frame("profile-top")
        composeRule.onNodeWithText("Гнев Астартес", substring = true).performScrollTo()
        composeRule.waitForIdle()
        frame("achievements")
        composeRule.onNodeWithText("Настроить цвета и прозрачность").performScrollTo()
        composeRule.waitForIdle()
        frame("theme-section")
        composeRule.onNodeWithText("Править программу").performScrollTo()
        composeRule.waitForIdle()
        frame("bottom")
    }

    // ---------- Вспомогательное ----------

    /**
     * Демо-состояние: профиль + шесть пройденных дней недели.
     * Ходьба ровно через публичный API репозитория — ключи prefs не дублируем.
     */
    private fun seedRepository(): TrackerRepository {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repo = TrackerRepository(context)
        repo.profileDone = true
        repo.updateHeight(183)
        repo.updateWeight(74.5)
        repo.updateGender(Gender.MALE)
        repo.restTimerEnabled = false

        // Программа идёт по календарю, а не по кнопкам: день прыгает сразу,
        // прошедшие тренировочные дни закрываем повторениями — иначе sync
        // отправит их в вопросы «Тренил?» при следующем закрытии приложения.
        repo.streakDays = 6
        repo.currentDayNumber = 7
        for (n in 1..6) {
            val day = repo.dayAt(n - 1)
            if (day is ProgramDay.Workout) repo.logWorkout(n, day.exercise, day.totalReps)
        }
        return repo
    }

    private fun startApp(repo: TrackerRepository) {
        scene.value = Scene.App(repo)
        if (!contentSet) {
            contentSet = true
            composeRule.setContent {
                when (val s = scene.value) {
                    is Scene.App -> TrackerApp(s.repo)
                    is Scene.Workout -> {
                        val day = s.repo.dayAt(s.repo.currentPosition) as ProgramDay.Workout
                        ExampleTheme {
                            WorkoutScreen(
                                day = day,
                                restTimerEnabled = false,
                                restTimerSeconds = s.repo.restTimerSeconds,
                                restTimerEndSignal = s.repo.restTimerEndSignal,
                                onBack = {},
                                onComplete = {}
                            )
                        }
                    }
                    null -> Unit
                }
            }
        }
        composeRule.waitForIdle()
    }

    /**
     * Скриншот вручную: decorView → measure/layout (если traversal не было) → draw(Canvas).
     * Так Robolectric рисует Compose через настоящий Skia (NATIVE graphics mode).
     */
    private fun capture(name: String, dir: File = outDir) {
        dir.mkdirs()
        val activity = composeRule.activity
        val decor = activity.window.decorView
        val dm = activity.resources.displayMetrics
        val w = dm.widthPixels.takeIf { it > 0 } ?: (384 * dm.density).toInt()
        val h = dm.heightPixels.takeIf { it > 0 } ?: (854 * dm.density).toInt()
        if (decor.width <= 0 || decor.height <= 0) {
            decor.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)
            )
            decor.layout(0, 0, w, h)
        }
        val bitmap = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        decor.draw(Canvas(bitmap))
        val file = File(dir, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("Пустой скриншот: ${file.absolutePath}", file.length() > 0)
    }

    private fun nodeCount(text: String, substring: Boolean = false): Int =
        composeRule.onAllNodesWithText(text, substring = substring).fetchSemanticsNodes().size

    private fun openProfile(repo: TrackerRepository) {
        composeRule.onNodeWithText("Уровень ${repo.level()}").performClick()
        composeRule.waitForIdle()
    }

    /**
     * Открыть экран тренировки через нижний CTA сегодняшней карточки («Старт», пока
     * день не сделан). Диалог дня (тап по карточке) — отдельное окно, в скриншот всё
     * равно не попадает; страховка — прямой рендер WorkoutScreen с теми же параметрами,
     * что передаёт TrackerApp.
     */
    private fun openWorkout(repo: TrackerRepository) {
        composeRule.onNodeWithText("Старт").performClick()
        composeRule.waitForIdle()
        if (nodeCount("Готово") == 0) renderWorkoutDirectly(repo)
    }

    private fun renderWorkoutDirectly(repo: TrackerRepository) {
        scene.value = Scene.Workout(repo)
        composeRule.waitForIdle()
    }
}