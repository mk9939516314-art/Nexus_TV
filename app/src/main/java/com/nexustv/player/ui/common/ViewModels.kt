package com.nexustv.player.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.nexustv.player.AppContainer
import com.nexustv.player.NexusApp

@Composable
fun appContainer(): AppContainer = (LocalContext.current.applicationContext as NexusApp).container

@Composable
inline fun <reified VM : ViewModel> nexusViewModel(
    crossinline create: (AppContainer, SavedStateHandle) -> VM,
): VM {
    val container = appContainer()
    return viewModel(
        factory = viewModelFactory {
            initializer { create(container, createSavedStateHandle()) }
        }
    )
}
