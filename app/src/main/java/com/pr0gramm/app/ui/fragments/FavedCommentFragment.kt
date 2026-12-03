package com.pr0gramm.app.ui.fragments

import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import com.pr0gramm.app.R
import com.pr0gramm.app.Settings
import com.pr0gramm.app.api.pr0gramm.Message
import com.pr0gramm.app.services.FavedCommentService
import com.pr0gramm.app.services.UserService
import com.pr0gramm.app.ui.MessageAdapter
import com.pr0gramm.app.ui.Pagination
import com.pr0gramm.app.ui.PaginationController
import com.pr0gramm.app.util.di.instance
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Liked comments of the signed-in user. Search is sent as the `q` parameter of
 * GET /api/profile/commentLikes, the same call pr0.app uses, and older pages
 * keep using `before`.
 */
class FavedCommentFragment : InboxFragment("FavedCommentFragment") {
    private val favedCommentService: FavedCommentService by instance()
    private val userService: UserService by instance()

    private var searchQuery: String? = null
    private var searchJob: Job? = null
    private var searchUiReady = false

    override fun getContentAdapter(): Pair<MessageAdapter, Pagination<Message>> {
        val loader = apiMessagePageLoader(requireContext()) { olderThan ->
            val username = userService.name
            if (username == null || !userService.isAuthorized) {
                return@apiMessagePageLoader Pagination.Page(listOf())
            }

            val page = favedCommentService.list(
                    Settings.contentType,
                    username,
                    olderThan,
                    searchQuery,
            )
            val messages = page.comments.map { FavedCommentService.commentToMessage(it) }
            Pagination.Page(messages, messages.lastOrNull()?.takeIf { page.hasOlder })
        }

        val pagination = Pagination(lifecycleScope, loader)

        val adapter = MessageAdapter(
                R.layout.row_inbox_message, actionListener, null,
                PaginationController(pagination))

        return Pair(adapter, pagination)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        views.searchBar.isVisible = true
        views.searchQuery.setOnEditorActionListener { _, actionId, event ->
            val pressedSearch = actionId == EditorInfo.IME_ACTION_SEARCH
                    || (event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN)
            if (pressedSearch) {
                applySearchFromField()
                true
            } else {
                false
            }
        }
        views.searchQuery.doAfterTextChanged {
            updateSearchChrome()
            if (searchUiReady) {
                scheduleSearch()
            }
        }
        views.searchClear.setOnClickListener {
            views.searchQuery.setText("")
            applySearchFromField()
        }
    }

    override fun onViewStateRestored(savedInstanceState: Bundle?) {
        super.onViewStateRestored(savedInstanceState)
        searchQuery = queryForApi()
        updateSearchChrome()
        searchUiReady = true
    }

    override fun onDestroyView() {
        searchJob?.cancel()
        searchJob = null
        searchUiReady = false
        super.onDestroyView()
    }

    private fun scheduleSearch() {
        searchJob?.cancel()
        searchJob = viewLifecycleOwner.lifecycleScope.launch {
            delay(SEARCH_DEBOUNCE_MS)
            applySearchFromField()
        }
    }

    private fun applySearchFromField() {
        searchJob?.cancel()
        updateSearchChrome()
        val next = queryForApi()
        if (next == searchQuery) {
            return
        }

        searchQuery = next
        reloadInboxContent()
    }

    private fun updateSearchChrome() {
        val raw = views.searchQuery.text?.toString().orEmpty()
        val length = raw.trim().length
        views.searchClear.isVisible = raw.isNotEmpty()
        views.searchHint.isVisible = length in 1 until MIN_QUERY_LENGTH
    }

    private fun queryForApi(): String? {
        return views.searchQuery.text?.toString()?.trim()?.takeIf { it.length >= MIN_QUERY_LENGTH }
    }

    companion object {
        private const val MIN_QUERY_LENGTH = 3
        private const val SEARCH_DEBOUNCE_MS = 300L
    }
}
