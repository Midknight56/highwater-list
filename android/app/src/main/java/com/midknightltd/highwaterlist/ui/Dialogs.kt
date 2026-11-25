package com.midknightltd.highwaterlist.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * The one dialog of the app. Material's AlertDialog draws its own default box when no colours are given, and the app
 * sets no Material colour scheme, so the box came out cream under light text (Pixel 6 report, 19 Nov). Every dialog
 * goes through here, and DialogContrastTest fails on a direct AlertDialog call anywhere else in ui/.
 */
@Composable
fun ThemedDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        modifier = modifier,
        dismissButton = dismissButton,
        title = title,
        text = text,
        containerColor = Tokens.p.surface,
        titleContentColor = Tokens.p.text,
        textContentColor = Tokens.p.text,
        iconContentColor = Tokens.p.text,
    )
}

/**
 * The one dropdown list of the app. Material's DropdownMenu has the same default cream box as AlertDialog, so the box
 * and the words take the palette here, and DialogContrastTest fails on a direct DropdownMenu call anywhere else in ui/.
 */
@Composable
fun <T> ThemedDropdown(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    options: List<Pair<T, String>>,
    onSelect: (T) -> Unit,
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismissRequest, containerColor = Tokens.p.surface) {
        options.forEach { (value, name) ->
            DropdownMenuItem(
                text = { Text(text = name, style = Type.body, color = Tokens.p.text) },
                onClick = { onSelect(value) },
            )
        }
    }
}
