package com.tecsup.control360mobile.ui.home

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.tecsup.control360mobile.R
import com.tecsup.control360mobile.ui.theme.Control360MobileTheme
import com.tecsup.control360mobile.viewmodel.HomeUiState
import com.tecsup.control360mobile.viewmodel.HomeViewModel

@Composable
fun HomeRoute(homeViewModel: HomeViewModel = viewModel()) {
    val uiState by homeViewModel.uiState.collectAsStateWithLifecycle()
    HomeScreen(uiState)
}

@Composable
private fun HomeScreen(uiState: HomeUiState) {
    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        Text(
            text = stringResource(R.string.home_greeting, uiState.greetingName),
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPreview() {
    Control360MobileTheme {
        HomeScreen(HomeUiState())
    }
}
