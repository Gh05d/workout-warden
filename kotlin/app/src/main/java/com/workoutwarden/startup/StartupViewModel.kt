package com.workoutwarden.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface StartupState {
    data object Loading : StartupState
    data object Ready : StartupState
    data class Failed(val message: String) : StartupState
}

/**
 * Runs the startup gate once and exposes it as state. The system splash stays
 * up while [StartupState.Loading]; a failure shows an error screen with retry
 * instead of a splash that never goes away.
 */
class StartupViewModel(private val initialize: suspend () -> Unit) : ViewModel() {
    private val _state = MutableStateFlow<StartupState>(StartupState.Loading)
    val state: StateFlow<StartupState> = _state.asStateFlow()

    init {
        run()
    }

    /** Only from [StartupState.Failed] — never two initializations at once. */
    fun retry() {
        if (_state.value is StartupState.Failed) run()
    }

    private fun run() {
        _state.value = StartupState.Loading
        viewModelScope.launch {
            _state.value = try {
                initialize()
                StartupState.Ready
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                // Throwable, not Exception: an ExceptionInInitializerError from a seed
                // object must show the retryable error screen, not crash every launch.
                StartupState.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
    }

    companion object {
        fun factory(initialize: suspend () -> Unit): ViewModelProvider.Factory =
            viewModelFactory { initializer { StartupViewModel(initialize) } }
    }
}
