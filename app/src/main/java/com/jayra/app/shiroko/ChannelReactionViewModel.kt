package com.jayra.app.shiroko

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch

class ChannelReactionViewModel(private val runner: ChannelReactionRunner) : ViewModel() {

    fun runReactions(targets: List<Pair<String, String>>) = flow {
        for (result in runner.runParallel(targets)) emit(result)
    }

    fun launchReactions(targets: List<Pair<String, String>>, onResult: (ShirokoReactionResult) -> Unit) {
        viewModelScope.launch {
            for (result in runner.runParallel(targets)) onResult(result)
        }
    }
}
