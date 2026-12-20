package com.synthesis.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.*
import com.synthesis.ui.i18n.Text
import com.synthesis.ui.i18n.tr
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.synthesis.ui.theme.*
import com.synthesis.viewmodel.HomeViewModel
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewInvestigationScreen(
    onNavigateBack: () -> Unit,
    onInvestigationCreated: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    var title by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }
    var submitError by rememberSaveable { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("NEW INVESTIGATION", color = TextPrimary) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack, modifier = Modifier.testTag("new_investigation_back")) {
                        Icon(Icons.Default.ArrowBack, contentDescription = tr("Back"), tint = TextPrimary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DarkBackground)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().background(DarkBackground).padding(padding).consumeWindowInsets(padding)
                .imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("WHAT DO YOU WANT TO INVESTIGATE?", style = MaterialTheme.typography.titleLarge, color = AccentCyan)

            OutlinedTextField(
                value = title,
                onValueChange = {
                    title = it
                    submitError = null
                },
                enabled = !isSubmitting,
                label = { Text("Investigation Title") },
                modifier = Modifier.fillMaxWidth().testTag("investigation_title"),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = TextSecondary
                )
            )

            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    submitError = null
                },
                enabled = !isSubmitting,
                label = { Text("Scientific Question / Query") },
                modifier = Modifier.fillMaxWidth().testTag("investigation_query"),
                minLines = 3,
                maxLines = 6,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary,
                    focusedBorderColor = AccentCyan,
                    unfocusedBorderColor = TextSecondary
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { })
            )

            if (submitError != null) {
                Text(
                    text = submitError!!,
                    color = AccentRed,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Button(
                onClick = {
                    if (!isSubmitting && title.isNotBlank() && query.isNotBlank()) {
                        isSubmitting = true
                        submitError = null
                        viewModel.createInvestigation(title, query) { result ->
                            isSubmitting = false
                            result.onSuccess { id ->
                                onInvestigationCreated(id)
                            }.onFailure { err ->
                                submitError = err.message ?: "Eroare la salvarea investigației."
                            }
                        }
                    }
                },
                enabled = !isSubmitting && title.isNotBlank() && query.isNotBlank(),
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("investigation_submit"),
                colors = ButtonDefaults.buttonColors(containerColor = AccentCyan)
            ) {
                Text(
                    if (isSubmitting) "SAVING..." else "START INVESTIGATION",
                    color = Color.Black
                )
            }
        }
    }
}
