package com.tecsup.control360mobile.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
internal fun LocationsScreen(plan: @Composable () -> Unit, sites: @Composable () -> Unit) {
    var showSites by rememberSaveable { mutableStateOf(false) }
    val screenState = rememberSaveableStateHolder()
    Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
            SingleChoiceSegmentedButtonRow(Modifier.widthIn(max = 440.dp).fillMaxWidth()) {
                SegmentedButton(
                    selected = !showSites, onClick = { showSites = false },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                ) { Text("Almacén") }
                SegmentedButton(
                    selected = showSites, onClick = { showSites = true },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                ) { Text("Sedes") }
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) {
            screenState.SaveableStateProvider(if (showSites) "sites" else "warehouse") {
                if (showSites) sites() else plan()
            }
        }
    }
}
