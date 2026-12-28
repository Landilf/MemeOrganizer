package ru.landilf.memeorganizer.presentation.common

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import ru.landilf.memeorganizer.R

@Composable
fun ErrorDetails(details: String) {
    var expanded by remember(details) { mutableStateOf(false) }
    TextButton(onClick = { expanded = !expanded }) {
        ButtonLabel(
            stringResource(
                if (expanded) R.string.developer_error_hide else R.string.developer_error_show
            )
        )
    }
    AnimatedExpander(expanded = expanded) {
        SelectionContainer {
            Text(
                text = details,
                modifier =
                    Modifier.heightIn(max = dialogListMaxHeight())
                        .verticalScroll(rememberScrollState()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
