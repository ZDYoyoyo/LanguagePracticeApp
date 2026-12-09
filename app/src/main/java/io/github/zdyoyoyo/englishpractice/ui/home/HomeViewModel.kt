package io.github.zdyoyoyo.englishpractice.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.zdyoyoyo.englishpractice.announce.Announcement
import io.github.zdyoyoyo.englishpractice.announce.AnnouncementRepository
import io.github.zdyoyoyo.englishpractice.data.AchievementRepository
import io.github.zdyoyoyo.englishpractice.data.ProgressRepository
import io.github.zdyoyoyo.englishpractice.domain.Achievement
import io.github.zdyoyoyo.englishpractice.data.StudyRepository
import io.github.zdyoyoyo.englishpractice.data.bank.BankHttpException
import io.github.zdyoyoyo.englishpractice.data.bank.QuestionBankRepository
import io.github.zdyoyoyo.englishpractice.data.bank.QuestionBankRepository.RefreshResult
import io.github.zdyoyoyo.englishpractice.data.model.Question
import io.github.zdyoyoyo.englishpractice.domain.DailyPicker
import io.github.zdyoyoyo.englishpractice.domain.StreakCalculator
import io.github.zdyoyoyo.englishpractice.ui.appContainer
import io.github.zdyoyoyo.englishpractice.util.AppClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HomeUiState(
    val bankVersion: Int = 0,
    val questionCount: Int = 0,
    val wrongCount: Int = 0,
    val totalAttempts: Int = 0,
    val distinctAnswered: Int = 0,
    val dueCount: Int = 0,
    val streak: StreakCalculator.Streak = StreakCalculator.Streak(0, 0, false),
    val dailyWord: Question? = null,
    val favoriteCount: Int = 0,
    val progress: DailyProgress = DailyProgress(),
    val bankMessage: String? = null,
)

/** 每日目標 / 連勝保護 / 模擬考 摘要 */
data class DailyProgress(
    val goal: Int = 10,
    val answeredToday: Int = 0,
    val freezes: Int = 0,
    /** 不為 null：昨天漏打卡，可以用連勝保護補回 */
    val repairableDay: Long? = null,
    val latestMockScore: Int? = null,
) {
    val goalReached: Boolean get() = answeredToday >= goal
}

/**
 * ViewModel：保存畫面狀態、處理畫面事件；螢幕旋轉時不會被重建。
 * 畫面只「觀察」uiState（StateFlow），資料變了畫面就自動更新。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(
    private val bank: QuestionBankRepository,
    study: StudyRepository,
    private val progressRepo: ProgressRepository,
    private val achievementsRepo: AchievementRepository,
    private val clock: AppClock,
    private val announcementRepo: AnnouncementRepository,
) : ViewModel() {

    /** 首頁最上面的公告橫幅（一次一則） */
    val announcement: StateFlow<Announcement?> = announcementRepo.active
        .map { it.firstOrNull() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onAnnouncementShown(id: String) = announcementRepo.markSeen(id)
    fun dismissAnnouncement(id: String) = announcementRepo.dismiss(id)

    /** 上次檢查線上題庫與公告的時間：從背景切回來時，超過 [REMOTE_CHECK_INTERVAL_MS] 才再檢查一次 */
    // 要宣告在 init 之前，否則 init 設的值會被這裡的初始值蓋掉
    private var lastRemoteCheckAt = 0L

    private val bankMessage = MutableStateFlow<String?>(null)
    /** 「今天」也是狀態：App 跨過午夜回到首頁時重新計算 */
    private val today = MutableStateFlow(clock.today().toEpochDay())

    private val dueCount = today.flatMapLatest { study.observeDueCount(it) }
    private val streak = today.flatMapLatest { study.observeStreak(it) }

    private val counts = combine(
        study.activeWrongCount, study.totalAttempts, dueCount, streak, study.favoriteCount,
    ) { w, t, d, s, f ->
        arrayOf<Any>(w, t, d, s, f)
    }

    private val progress = combine(
        progressRepo.dailyGoal,
        today.flatMapLatest { progressRepo.observeAnsweredOn(it) },
        progressRepo.freezes,
        today.flatMapLatest { progressRepo.observeRepairableDay(it) },
        progressRepo.observeMockResults(1),
    ) { goal, answered, freezes, repairable, mocks ->
        DailyProgress(goal, answered, freezes, repairable, mocks.firstOrNull()?.estimatedScore)
    }

    private val extras = combine(study.distinctAnswered, progress) { d, p -> d to p }

    val uiState: StateFlow<HomeUiState> = combine(bank.bank, counts, bankMessage, today, extras) { b, c, msg, day, ex ->
        val (distinct, prog) = ex
        HomeUiState(
            bankVersion = b?.version ?: 0,
            questionCount = b?.questions?.size ?: 0,
            wrongCount = c[0] as Int,
            totalAttempts = c[1] as Int,
            distinctAnswered = distinct,
            dueCount = c[2] as Int,
            streak = c[3] as StreakCalculator.Streak,
            favoriteCount = c[4] as Int,
            progress = prog,
            dailyWord = b?.let { DailyPicker.dailyWord(it.questions, day) },
            bankMessage = msg,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        viewModelScope.launch {
            bank.ensureLoaded()
            refreshBank()
        }
        lastRemoteCheckAt = clock.nowMillis()
        viewModelScope.launch {
            announcementRepo.loadCached()
            announcementRepo.refresh()
        }
    }

    private val _newAchievements = MutableStateFlow<List<Achievement>>(emptyList())
    val newAchievements: StateFlow<List<Achievement>> = _newAchievements
    fun dismissAchievements() { _newAchievements.value = emptyList() }

    private val _freezeMessage = MutableStateFlow<String?>(null)
    val freezeMessage: StateFlow<String?> = _freezeMessage

    /** 使用一次連勝保護補回昨天 */
    fun useFreeze() {
        viewModelScope.launch {
            _freezeMessage.value = if (progressRepo.useFreeze()) "🛡️ 已補回昨天的打卡，連勝繼續！" else "無法使用連勝保護"
        }
    }

    /** 看完獎勵廣告：取得一次保護並立刻使用 */
    fun onFreezeAdRewarded() {
        progressRepo.addFreeze()
        useFreeze()
    }

    fun onAdUnavailable() {
        _freezeMessage.value = "廣告還沒準備好，請稍後再試"
    }

    fun onResume() {
        today.value = clock.today().toEpochDay()
        val now = clock.nowMillis()
        if (lastRemoteCheckAt != 0L && now - lastRemoteCheckAt >= REMOTE_CHECK_INTERVAL_MS) {
            lastRemoteCheckAt = now
            refreshBank()
            viewModelScope.launch { announcementRepo.refresh() }
        }
        // 回到首頁時檢查成就（例如連續打卡天數類的）
        viewModelScope.launch {
            val fresh = achievementsRepo.checkAndUnlock()
            if (fresh.isNotEmpty()) _newAchievements.value = _newAchievements.value + fresh
        }
    }

    fun refreshBank() {
        viewModelScope.launch {
            bankMessage.value = when (val r = bank.refreshIfNeeded()) {
                is RefreshResult.Updated -> "題庫已更新到 v${r.version}（${r.questionCount} 題）"
                is RefreshResult.UpToDate -> null
                is RefreshResult.AppTooOld -> "有新題庫，但需要更新 App 才能使用"
                is RefreshResult.Failed ->
                    if (r.error is BankHttpException) "線上題庫尚未發布，使用 App 內建題庫" else "目前離線，使用本機題庫"
            }
        }
    }

    companion object {
        /** App 一直開在背景時，切回首頁最多每 5 分鐘檢查一次新題庫與公告 */
        const val REMOTE_CHECK_INTERVAL_MS = 5 * 60 * 1000L

        val Factory = viewModelFactory {
            initializer {
                val c = appContainer()
                HomeViewModel(c.questionBank, c.study, c.progress, c.achievements, c.clock, c.announcements)
            }
        }
    }
}
