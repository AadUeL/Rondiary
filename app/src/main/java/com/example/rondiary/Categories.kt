package com.example.rondiary

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.rondiary.ui.theme.LocalRd

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip

// открывает экран «Профиль» (значение подставляет AppRoot)
val LocalOpenSettings = staticCompositionLocalOf<() -> Unit> { {} }

@Composable
fun NewCategoryDialog(onCreate: (String) -> Unit, onDismiss: () -> Unit) {
    val c = LocalRd.current
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card, titleContentColor = c.text, textContentColor = c.text,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Новая категория") },
        text = {
            OutlinedTextField(
                value = name, onValueChange = { name = it.take(30) },
                placeholder = { Text("Например: Работа", color = c.hint) }, singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = c.text, unfocusedTextColor = c.text,
                    focusedBorderColor = c.accent, unfocusedBorderColor = c.line,
                    cursorColor = c.accent
                )
            )
        },
        confirmButton = {
            TextButton(onClick = { onCreate(name) }, enabled = name.isNotBlank()) {
                Text("Создать", color = if (name.isNotBlank()) c.accent else c.hint)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена", color = c.hint) } }
    )
}

// [КАТЕГОРИЯ У СООБЩЕНИЯ] перенос записи в другую категорию
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun CategoryPickerDialog(
    current: String?,
    categories: List<LocalCategory>,
    onPick: (String?) -> Unit,
    onDismiss: () -> Unit
) {
    val c = LocalRd.current
    @Composable
    fun Pill(label: String, active: Boolean, onClick: () -> Unit) {
        Text(
            label, fontSize = 14.sp, maxLines = 1,
            color = if (active) c.onAccent else c.chipText,
            modifier = Modifier.clip(RoundedCornerShape(50))
                .background(if (active) c.accent else c.chip)
                .rdClick(onClick)
                .padding(horizontal = 14.dp, vertical = 6.dp)
        )
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card, titleContentColor = c.text, textContentColor = c.text,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Поместить в категорию") },
        text = {
            Column {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Pill("Главная", current == null) { onPick(null) }
                    categories.forEach { cat -> Pill(cat.name, current == cat.id) { onPick(cat.id) } }
                }
                if (categories.isEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text("Сначала создайте категорию кнопкой + в поле ввода", fontSize = 13.sp, color = c.hint)
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Закрыть", color = c.hint) } }
    )
}