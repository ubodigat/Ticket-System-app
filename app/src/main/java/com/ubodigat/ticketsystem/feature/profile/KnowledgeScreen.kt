package com.ubodigat.ticketsystem.feature.profile

import android.text.Html
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.ubodigat.ticketsystem.R
import com.ubodigat.ticketsystem.core.designsystem.EmptyState
import com.ubodigat.ticketsystem.core.designsystem.ErrorState
import com.ubodigat.ticketsystem.core.designsystem.LoadState
import com.ubodigat.ticketsystem.core.designsystem.SkeletonList
import com.ubodigat.ticketsystem.core.model.KnowledgeArticle
import com.ubodigat.ticketsystem.core.session.SessionManager
import com.ubodigat.ticketsystem.navigation.Navigator
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class KnowledgeViewModel @Inject constructor(private val session: SessionManager) : ViewModel() {
    private val _articles = MutableStateFlow<LoadState<List<KnowledgeArticle>>>(LoadState.Loading)
    val articles = _articles.asStateFlow()
    init { load() }
    fun load() = viewModelScope.launch {
        session.call { knowledgeArticles().articles }.fold(
            onSuccess = { _articles.value = LoadState.Success(it) },
            onFailure = { _articles.value = LoadState.Failure(it) },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KnowledgeScreen(navigator: Navigator, viewModel: KnowledgeViewModel = hiltViewModel()) {
    val articles by viewModel.articles.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<KnowledgeArticle?>(null) }
    Scaffold(topBar = {
        TopAppBar(
            title = { Text(selected?.title ?: stringResource(R.string.profile_knowledge)) },
            navigationIcon = { IconButton(onClick = { if (selected == null) navigator.back() else selected = null }) {
                Icon(Icons.AutoMirrored.Outlined.ArrowBack, stringResource(R.string.action_back))
            } },
        )
    }) { padding ->
        if (selected != null) {
            val text = remember(selected) { Html.fromHtml(selected!!.content, Html.FROM_HTML_MODE_COMPACT).toString() }
            Text(text, Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp))
        } else Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query, onValueChange = { query = it },
                leadingIcon = { Icon(Icons.Outlined.Search, null) },
                placeholder = { Text(stringResource(R.string.ticket_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
            )
            when (val state = articles) {
                LoadState.Loading -> SkeletonList()
                is LoadState.Failure -> ErrorState(state.error, onRetry = viewModel::load)
                is LoadState.Success -> {
                    val filtered = state.data.filter { it.title.contains(query, ignoreCase = true) || it.content.contains(query, ignoreCase = true) }
                    if (filtered.isEmpty()) EmptyState(stringResource(R.string.profile_knowledge_empty))
                    else LazyColumn {
                        items(filtered, key = { it.id }) { article ->
                            ListItem(
                                modifier = Modifier.clickable { selected = article },
                                headlineContent = { Text(article.title) },
                                supportingContent = article.category?.let { { Text(it) } },
                            )
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
