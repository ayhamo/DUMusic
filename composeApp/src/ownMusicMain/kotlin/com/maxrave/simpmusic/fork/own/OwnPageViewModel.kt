package com.maxrave.simpmusic.fork.own

import androidx.lifecycle.viewModelScope
import com.maxrave.simpmusic.viewModel.base.BaseViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.simpmusic.fork.ownmusic.OwnLibrary
import org.simpmusic.fork.ownmusic.OwnPage
import org.simpmusic.fork.sources.SourceException
import org.simpmusic.fork.sources.model.SourceKey

data class OwnPageState(
    val page: OwnPage? = null,
    val loading: Boolean = true,
    val problem: String? = null,
)

/** One album, artist, playlist or genre. */
class OwnPageViewModel(
    private val library: OwnLibrary,
) : BaseViewModel() {
    private val _state = MutableStateFlow(OwnPageState())
    val state: StateFlow<OwnPageState> = _state.asStateFlow()
    private var job: Job? = null

    fun open(key: String) {
        val parsed = SourceKey.parse(key)
        if (parsed == null || _state.value.page?.key == parsed) return
        work { library.page(parsed) }
    }

    fun retry(key: String) = if (_state.value.page == null) open(key) else more()

    fun more() {
        val now = _state.value
        if (!now.loading && now.page?.next != null) work { page -> page?.let { library.more(it) } }
    }

    fun play(index: Int) {
        val page = _state.value.page ?: return
        playOwn(page.songs, index, page.title, page.key)
    }

    /** All of it, also what the page hasn't loaded yet. */
    fun playAll(shuffled: Boolean) {
        val page = _state.value.page ?: return
        if (_state.value.loading) return
        work { now ->
            val songs = library.everySong(page)
            playOwn(if (shuffled) songs.shuffled() else songs, 0, page.title, page.key.takeUnless { shuffled })
            now
        }
    }

    private fun work(change: suspend (OwnPage?) -> OwnPage?) {
        job?.cancel()
        _state.update { it.copy(loading = true, problem = null) }
        job =
            viewModelScope.launch {
                try {
                    val page = change(_state.value.page)
                    _state.update { it.copy(page = page, loading = false) }
                } catch (e: SourceException) {
                    _state.update { it.copy(loading = false, problem = e.message) }
                }
            }
    }
}
