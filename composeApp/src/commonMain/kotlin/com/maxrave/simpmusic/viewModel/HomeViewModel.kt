/*
 * SimpMusic - https://github.com/maxrave-dev/SimpMusic
 * Copyright (C) 2023-present maxrave-dev and contributors
 *
 * Licensed under the GNU General Public License v3.0 with additional terms
 * under section 7 (see the LICENSE file). In short:
 * - Do not use this code in closed-source or non-GPL software. Any software
 *   that includes it and is distributed must be released, with its full
 *   source code, under the GPL v3.
 * - Keep this notice intact and show "Based on SimpMusic by maxrave-dev"
 *   in the app's About or Credits screen.
 * - Give modified versions a different name, application ID and icon, and do
 *   not use the SimpMusic name or logo.
 * - Do not use this code to train, fine-tune or evaluate AI models.
 *
 * Violations will be reported, including DMCA takedown notices to the
 * hosting service or app store.
 */

package com.maxrave.simpmusic.viewModel

import androidx.lifecycle.viewModelScope
import com.maxrave.common.SELECTED_LANGUAGE
import com.maxrave.common.SUPPORTED_LANGUAGE
import com.maxrave.domain.data.entities.SongEntity
import com.maxrave.domain.data.model.blocked.withoutBlocked
import com.maxrave.domain.data.model.home.HomeDataCombine
import com.maxrave.domain.data.model.home.HomeItem
import com.maxrave.domain.data.model.home.chart.Chart
import com.maxrave.domain.data.model.mood.Mood
import com.maxrave.domain.manager.DataStoreManager
import com.maxrave.domain.manager.DataStoreManager.Values.TRUE
import com.maxrave.domain.repository.BlockedContentRepository
import com.maxrave.domain.repository.HomeRepository
import com.maxrave.domain.utils.Resource
import com.maxrave.logger.Logger
import com.maxrave.simpmusic.fork.home.HomeAccount // fork
import com.maxrave.simpmusic.fork.home.HomeFeed // fork
import com.maxrave.simpmusic.fork.home.loadWithRetries // fork
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.withIndex // fork
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import simpmusic.composeapp.generated.resources.Res
import simpmusic.composeapp.generated.resources.home_offline_title // fork
import simpmusic.composeapp.generated.resources.music_video
import simpmusic.composeapp.generated.resources.new_release
import simpmusic.composeapp.generated.resources.song
import simpmusic.composeapp.generated.resources.view_count
import com.maxrave.domain.manager.NetworkPrefs
import com.maxrave.ktorext.network.AppNetwork
import kotlinx.coroutines.flow.map
import com.maxrave.domain.manager.DataStoreManager.Values.FALSE

class HomeViewModel(
    private val dataStoreManager: DataStoreManager,
    private val homeRepository: HomeRepository,
    private val blockedContentRepository: BlockedContentRepository,
) : BaseViewModel() {
    private val _homeItemList: MutableStateFlow<List<HomeItem>> =
        MutableStateFlow(arrayListOf())
    val homeItemList: StateFlow<List<HomeItem>> = _homeItemList

    private var _homeListState = MutableStateFlow<ListState>(ListState.IDLE)
    val homeListState: StateFlow<ListState> = _homeListState

    private var _continuation = MutableStateFlow<String?>(null)
    val continuation: StateFlow<String?> = _continuation

    private val _exploreMoodItem: MutableStateFlow<Mood?> = MutableStateFlow(null)
    val exploreMoodItem: StateFlow<Mood?> = _exploreMoodItem
    private val _accountInfo: MutableStateFlow<Pair<String?, String?>?> = MutableStateFlow(null)
    val accountInfo: StateFlow<Pair<String?, String?>?> = _accountInfo

    private var homeJob: Job? = null

    // fork: what a failed reload may keep, see getHomeItemList
    private var moreJob: Job? = null
    private var shownFeed: HomeFeed? = null

    /** Whose new releases and moods are on screen. They stay when only the chip changes. */ // fork
    private var shownAccount: HomeAccount? = null // fork
    private var lastLoadFailed = false
    private val account =
        combine(dataStoreManager.cookie, dataStoreManager.pageId, dataStoreManager.authUser) { cookie, pageId, authUser ->
            HomeAccount(cookie, pageId, authUser)
        }.distinctUntilChanged()

    val showSnackBarErrorState = MutableSharedFlow<String>()

    private val _chart: MutableStateFlow<Chart?> = MutableStateFlow(null)
    val chart: StateFlow<Chart?> = _chart
    private val _newRelease: MutableStateFlow<List<HomeItem>> = MutableStateFlow(arrayListOf())
    val newRelease: StateFlow<List<HomeItem>> = _newRelease
    var regionCodeChart: MutableStateFlow<String?> = MutableStateFlow(null)

    val loading = MutableStateFlow<Boolean>(true)
    val loadingChart = MutableStateFlow<Boolean>(true)
    private var regionCode: String = ""
    private var language: String = ""

    private val _songEntity: MutableStateFlow<SongEntity?> = MutableStateFlow(null)
    val songEntity: StateFlow<SongEntity?> = _songEntity

    private var _params: MutableStateFlow<String?> = MutableStateFlow(null)
    val params: StateFlow<String?> = _params

    // For showing alert that should log in to YouTube
    private val _showLogInAlert: MutableStateFlow<Boolean> = MutableStateFlow(false)
    val showLogInAlert: StateFlow<Boolean> = _showLogInAlert

    val dataSyncId =
        dataStoreManager
            .dataSyncId
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private val _mainHomeThumbnail: MutableStateFlow<String?> = MutableStateFlow(null)
    val mainHomeThumbnail: StateFlow<String?> = _mainHomeThumbnail

    // The page background image YouTube sends with Home, null when it sends none.
    private val _homeBackground: MutableStateFlow<String?> = MutableStateFlow(null)
    val homeBackground: StateFlow<String?> = _homeBackground

    // Downloaded music only: Home shows its own state instead of the feed.
    private val _offlineOnly = MutableStateFlow(false)
    val offlineOnly: StateFlow<Boolean> = _offlineOnly

    fun turnOffOfflineOnly() {
        viewModelScope.launch { dataStoreManager.putString(NetworkPrefs.OFFLINE_ONLY, FALSE) }
    }

    init {
        if (runBlocking { dataStoreManager.cookie.first() }.isEmpty() &&
            runBlocking {
                dataStoreManager.shouldShowLogInRequiredAlert.first() == TRUE
            }
        ) {
            _showLogInAlert.update { true }
        }
        homeJob = Job()
        viewModelScope.launch {
            dataStoreManager.getString(NetworkPrefs.OFFLINE_ONLY).map { it == TRUE }.distinctUntilChanged().collect { on ->
                val wasOn = _offlineOnly.value
                _offlineOnly.value = on
                if (wasOn && !on) {
                    // The network gate opens when AppNetwork hears of it, which can be a moment after this.
                    AppNetwork.settings.first { !it.offlineOnly }
                    getHomeItemList(params.value)
                }
            }
        }
        // A page arrives without what was blocked before it; this takes out what is blocked while it is up.
        viewModelScope.launch {
            blockedContentRepository.blocked.collect { blocked ->
                _homeItemList.update { it.withoutBlocked(blocked) }
                _newRelease.update { it.withoutBlocked(blocked) }
            }
        }
        viewModelScope.launch {
            regionCodeChart.value = dataStoreManager.chartKey.first()
            exploreChart(regionCodeChart.value ?: "ZZ")
            language = dataStoreManager.getString(SELECTED_LANGUAGE).first()
                ?: SUPPORTED_LANGUAGE.codes.first()
            //  refresh when region change
            val job1 =
                launch {
                    dataStoreManager.location.distinctUntilChanged().collect {
                        regionCode = it
                        getHomeItemList(params.value)
                    }
                }
            //  refresh when language change
            val job2 =
                launch {
                    dataStoreManager.language.distinctUntilChanged().collect {
                        language = it
                        getHomeItemList(params.value)
                    }
                }
            val job3 =
                launch {
                    account.collect { // fork: also another account of the same sign-in
                        getHomeItemList(params.value)
                        _accountInfo.emit(
                            Pair(
                                dataStoreManager.getString("AccountName").first(),
                                dataStoreManager.getString("AccountThumbUrl").first(),
                            ),
                        )
                    }
                }
            val job4 =
                launch {
                    params.collectLatest {
                        getHomeItemList(it)
                    }
                }
            val job5 =
                launch {
                    account // fork
                        .withIndex()
                        .collectLatest { (index, now) ->
                            if (now.cookie.isNotEmpty() || index > 0) {
                                Logger.w(tag, "Cookie changed, refreshing home")
                                loading.value = true
                                delay(1000) // To wait for the cookie to be saved properly
                                // fork: the load before this one may still have asked as the old account
                                if (index > 0) {
                                    shownFeed = null
                                    shownAccount = null
                                }
                                getHomeItemList(params.value)
                            }
                        }
                }
            val job6 =
                launch {
                    homeItemList.collectLatest { list ->
                        _mainHomeThumbnail.value =
                            list
                                .firstOrNull()
                                ?.contents
                                ?.firstOrNull()
                                ?.thumbnails
                                ?.lastOrNull()
                                ?.url
                    }
                }
            job1.join()
            job2.join()
            job3.join()
            job4.join()
            job5.join()
            job6.join()
        }
    }

    fun doneShowLogInAlert(neverShowAgain: Boolean = false) {
        viewModelScope.launch {
            _showLogInAlert.update { false }
            if (neverShowAgain) {
                dataStoreManager.setShouldShowLogInRequiredAlert(false)
            }
        }
    }

    // fork: a failed load keeps what is on screen for the same account and chip, and is tried again a few times.
    // The idea is Metrolist's (GPL-3.0, 21bae2d45).
    fun getHomeItemList(params: String? = null) {
        moreJob?.cancel()
        loading.value = true
        _homeListState.value = ListState.LOADING
        loadHome(params, quiet = false)
    }

    /** For the return to the app: loads again only if the last load failed. */
    fun retryFailedLoad() {
        if (lastLoadFailed && !_offlineOnly.value) loadHome(params.value, quiet = true)
    }

    /** [quiet] and every retry leave the screen as it is until there is something new to show. */
    private fun loadHome(
        params: String?,
        quiet: Boolean,
    ) {
        language =
            runBlocking {
                dataStoreManager.getString(SELECTED_LANGUAGE).first()
                    ?: SUPPORTED_LANGUAGE.codes.first()
            }
        regionCode = runBlocking { dataStoreManager.location.first() }
        homeJob?.cancel()
        homeJob =
            viewModelScope.launch {
                val feed = HomeFeed(account.first(), params)
                loadWithRetries { isRetry ->
                    lastLoadFailed = false
                    val loaded = loadHomeOnce(feed)
                    lastLoadFailed = !loaded
                    if (!loaded) {
                        keepOrClearShelves(feed)
                        loading.value = false
                        if (!quiet && !isRetry && !_offlineOnly.value && _homeItemList.value.isNotEmpty()) {
                            makeToast(getString(Res.string.home_offline_title))
                        }
                    }
                    loaded || _offlineOnly.value
                }
            }
    }

    private fun keepOrClearShelves(asked: HomeFeed) {
        if (shownFeed != asked) {
            shownFeed = null
            _continuation.value = null
            _homeItemList.value = listOf()
            _homeBackground.value = null
        }
        if (_homeListState.value == ListState.LOADING) {
            _homeListState.value = if (_continuation.value.isNullOrEmpty()) ListState.PAGINATION_EXHAUST else ListState.IDLE
        }
    }

    /** True once the shelves of [feed] are on screen. */
    private suspend fun loadHomeOnce(feed: HomeFeed): Boolean {
        val sameAccount = shownAccount == feed.account
        var loaded = false
        combine(
            homeRepository.getHomeData(
                feed.chip,
                getString(Res.string.view_count),
                getString(Res.string.song),
            ),
            homeRepository.getMoodAndMomentsData(),
            homeRepository.getChartData(dataStoreManager.chartKey.first()),
            homeRepository.getNewRelease(
                getString(Res.string.new_release),
                getString(Res.string.music_video),
            ),
        ) { home, exploreMood, exploreChart, newRelease ->
            HomeDataCombine(home, exploreMood, exploreChart, newRelease)
        }.collect { result ->
            val home = result.home
            Logger.d("home size", "${home.data?.second?.size}")
            val exploreMoodItem = result.mood
            val chart = result.chart
            val newRelease = result.newRelease
            val shelves = home.data?.second
            // Once per load: the moods can bring a second result, after the next page was added.
            if (!loaded && home is Resource.Success && !shelves.isNullOrEmpty()) {
                loaded = true
                moreJob?.cancel()
                shownFeed = feed
                shownAccount = feed.account
                _continuation.value = home.data?.first
                _homeItemList.value = shelves
                _homeBackground.value = home.data?.third
                _homeListState.value = if (_continuation.value.isNullOrEmpty()) ListState.PAGINATION_EXHAUST else ListState.IDLE
            }
            if (chart is Resource.Success) _chart.value = chart.data
            when {
                newRelease is Resource.Success -> _newRelease.value = newRelease.data ?: arrayListOf()
                !sameAccount -> _newRelease.value = arrayListOf()
            }
            when {
                exploreMoodItem is Resource.Success -> _exploreMoodItem.value = exploreMoodItem.data
                !sameAccount -> _exploreMoodItem.value = null
            }
            regionCodeChart.value = dataStoreManager.chartKey.first()
            Logger.d("HomeViewModel", "getHomeItemList: $result")
            dataStoreManager.cookie.first().let {
                if (it != "") {
                    _accountInfo.emit(
                        Pair(
                            dataStoreManager.getString("AccountName").first(),
                            dataStoreManager.getString("AccountThumbUrl").first(),
                        ),
                    )
                }
            }
            when {
                home is Resource.Error -> home.message
                exploreMoodItem is Resource.Error -> exploreMoodItem.message
                chart is Resource.Error -> chart.message
                else -> null
            }?.let {
                showSnackBarErrorState.emit(it)
                Logger.w("Error", "getHomeItemList: ${home.message}")
                Logger.w("Error", "getHomeItemList: ${exploreMoodItem.message}")
                Logger.w("Error", "getHomeItemList: ${chart.message}")
            }
            if (loaded) loading.value = false
        }
        return loaded
    }
    // end fork

    /** A shelf's "Play all": YouTube's own finite queue of that shelf's songs. */
    fun playAll(item: HomeItem) {
        item.playAllEndpoint?.let { playFromEndpoint(it, item.title) }
    }

    fun getContinueHomeItem(continuation: String?) {
        moreJob?.cancel() // fork
        moreJob = viewModelScope.launch { // fork: a new Home must not get the old one's next page
            if (continuation.isNullOrEmpty()) {
                _homeListState.value = ListState.PAGINATION_EXHAUST
                return@launch
            } else {
                log("Get more home item with continuation: $continuation")
                _homeListState.value = ListState.PAGINATING
                homeRepository
                    .getHomeDataContinue(
                        continuation,
                        getString(Res.string.view_count),
                        getString(Res.string.song),
                    ).collect { home ->
                        when (home) {
                            is Resource.Success -> {
                                _continuation.value = home.data?.first
                                val newItems = home.data?.second ?: listOf()
                                _homeItemList.update { it + newItems }
                                if (home.data?.first.isNullOrEmpty()) {
                                    _homeListState.value = ListState.PAGINATION_EXHAUST
                                } else {
                                    _homeListState.value = ListState.IDLE
                                }
                            }

                            is Resource.Error -> {
                                _continuation.value = null
                                Logger.w(tag, "getContinueHomeItem: ${home.message}")
                                showSnackBarErrorState.emit(home.message ?: "Unknown error")
                                _homeListState.value = ListState.PAGINATION_EXHAUST
                            }
                        }
                    }
            }
        }
    }

    fun exploreChart(region: String) {
        viewModelScope.launch {
            loadingChart.value = true
            homeRepository
                .getChartData(
                    region,
                ).collect { values ->
                    regionCodeChart.value = region
                    dataStoreManager.setChartKey(region)
                    when (values) {
                        is Resource.Success -> {
                            _chart.value = values.data
                        }

                        else -> {
                            _chart.value = null
                        }
                    }
                    loadingChart.value = false
                }
        }
    }

    fun setParams(params: String?) {
        _params.value = params
    }

    override fun onCleared() {
        super.onCleared()
        homeJob?.cancel()
    }

    companion object {
        // Home params
        const val HOME_PARAMS_RELAX = "ggM8SgQIBxADSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_SLEEP = "ggM8SgQIBxABSgQIBRADSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_ENERGIZE = "ggM8SgQIBxABSgQIBRABSgQICRADSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_SAD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChADSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_ROMANCE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRADSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_FEEL_GOOD = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBADSgQIBBABSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_WORKOUT = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBADSgQIDhABSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_PARTY = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhADSgQIAxABSgQIBhAB"
        const val HOME_PARAMS_COMMUTE = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxADSgQIBhAB"
        const val HOME_PARAMS_FOCUS = "ggM8SgQIBxABSgQIBRABSgQICRABSgQIChABSgQIDRABSgQICBABSgQIBBABSgQIDhABSgQIAxABSgQIBhAD"
    }
}