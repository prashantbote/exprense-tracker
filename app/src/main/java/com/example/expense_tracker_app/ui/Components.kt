package com.example.expense_tracker_app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.domain.format
import com.example.expense_tracker_app.domain.parsePaise
import java.time.LocalDate

val CardShape = RoundedCornerShape(22.dp)

@Composable
fun SoftCard(
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    padding: PaddingValues = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = Column(
    modifier.shadow(6.dp, CardShape, ambientColor = Color(0x40234E69), spotColor = Color(0x40234E69)).background(color, CardShape).clip(CardShape)
        .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(padding),
    content = content,
)

@Composable
fun Heading(text: String, modifier: Modifier = Modifier) = Text(text, modifier.semantics { heading() }, style = Type.heading)

/** Icon in a soft circle, two lines of text and an amount. */
@Composable
fun MoneyRow(
    icon: String, tint: Color, title: String, detail: String, amount: String,
    detailColor: Color = Muted, detailBold: Boolean = false, amountColor: Color = Ink, last: Boolean = false, onClick: (() -> Unit)? = null,
) = Column {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).heightIn(min = 56.dp).padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).background(tint, CircleShape), contentAlignment = Alignment.Center) { Glyph(icon, size = 20.dp) }
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (detail.isNotEmpty()) Text(detail, style = if (detailBold) Type.caption.copy(fontWeight = Type.bodyBold.fontWeight) else Type.caption, color = detailColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Text(amount, style = Type.bodyBold, color = amountColor)
    }
    if (!last) HorizontalDivider(color = Line)
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 52.dp), enabled = enabled, shape = RoundedCornerShape(26.dp),
    colors = ButtonDefaults.buttonColors(containerColor = Blue, contentColor = Color.White),
) { Text(text, style = Type.bodyBold) }

@Composable
fun AmberButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Button(
    onClick, modifier.heightIn(min = 44.dp), shape = CardShape, contentPadding = PaddingValues(horizontal = 18.dp),
    colors = ButtonDefaults.buttonColors(containerColor = Amber, contentColor = Ink),
) { Text(text, style = Type.smallMedium.copy(fontWeight = Type.bodyBold.fontWeight)) }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, color: Color = Blue, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick, modifier.heightIn(min = 48.dp), enabled = enabled) { Text(text, style = Type.smallMedium, color = if (enabled) color else Muted) }

@Composable
fun Chip(text: String, on: Boolean, off: Color = Color.White, icon: String? = null, onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(20.dp)).background(if (on) Blue else off).clickable(role = Role.Button, onClick = onClick)
        .semantics { selected = on }.heightIn(min = 40.dp).padding(horizontal = 16.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
) {
    if (icon != null) Glyph(icon, size = 16.dp, tint = if (on) Color.White else Ink)
    Text(text, style = Type.smallMedium, color = if (on) Color.White else Ink, maxLines = 1)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chips(content: @Composable () -> Unit) =
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(),
    keyboard: KeyboardType = KeyboardType.Text, password: Boolean = false, error: String? = null, hint: String? = null,
    capitalize: KeyboardCapitalization = KeyboardCapitalization.None, prefix: String? = null,
) {
    var visible by remember { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, modifier, label = { Text(label) }, singleLine = true, isError = error != null, shape = RoundedCornerShape(16.dp), textStyle = Type.body,
        supportingText = (error ?: hint)?.let { { Text(it, style = Type.caption) } },
        prefix = prefix?.let { { Text(it, style = Type.body) } },
        visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
        trailingIcon = if (password) { { TextButton({ visible = !visible }) { Text(if (visible) "Hide" else "Show", style = Type.caption, color = Blue) } } } else null,
        keyboardOptions = KeyboardOptions(capitalization = capitalize, keyboardType = if (password) KeyboardType.Password else keyboard, autoCorrectEnabled = !password),
        colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White, errorContainerColor = Color.White, unfocusedBorderColor = Color(0xFFC3D3DC)),
    )
}

/** Accepts only what can become an amount. */
@Composable
fun AmountField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier.fillMaxWidth(), hint: String? = null) =
    Field(label, value, { v -> val c = v.filter { it.isDigit() || it == '.' }; if (c.isEmpty() || parsePaise(c) != null) onChange(c) }, modifier, KeyboardType.Decimal, prefix = "₹", hint = hint)

@Composable
fun SwitchRow(title: String, detail: String, on: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.bodyMedium)
        Text(detail, style = Type.caption, color = Muted)
    }
    Spacer(Modifier.width(12.dp))
    Switch(on, onChange, enabled = enabled)
}

@Composable
fun LinkRow(title: String, detail: String = "", color: Color = Ink, last: Boolean = false, onClick: () -> Unit) = Column {
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick).heightIn(min = 56.dp).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.bodyMedium, color = color)
            if (detail.isNotEmpty()) Text(detail, style = Type.caption, color = Muted)
        }
        Glyph("forward", size = 18.dp, tint = Muted)
    }
    if (!last) HorizontalDivider(color = Line)
}

@Composable
fun SettingsButton(onClick: () -> Unit) = IconButton(onClick) { Glyph("settings", "Settings") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String, onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) = ModalBottomSheet(
    onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Cream, contentColor = Ink,
    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
) {
    Column(
        Modifier.fillMaxWidth().imePadding().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(title, Modifier.semantics { heading() }, style = Type.screen)
        content()
    }
}

@Composable
fun Confirm(title: String, text: String, action: String, onClose: () -> Unit, onConfirm: () -> Unit) = AlertDialog(
    onDismissRequest = onClose, title = { Text(title, style = Type.heading) }, text = { Text(text, style = Type.small) }, containerColor = Color.White,
    confirmButton = { QuietButton(action, color = More) { onClose(); onConfirm() } }, dismissButton = { QuietButton("Cancel", onClick = onClose) },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateChip(date: LocalDate, pattern: String = "d MMM yyyy", on: Boolean = true, label: String = date.format(pattern), off: Color = Color.White, onPick: (LocalDate) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Chip(label, on, off) { open = true }
    if (open) {
        // The picker works in UTC days, so plain epoch days convert exactly.
        val state = rememberDatePickerState(initialSelectedDateMillis = date.toEpochDay() * 86_400_000L)
        DatePickerDialog(
            { open = false },
            confirmButton = { QuietButton("OK") { state.selectedDateMillis?.let { onPick(LocalDate.ofEpochDay(Math.floorDiv(it, 86_400_000L))) }; open = false } },
            dismissButton = { QuietButton("Cancel") { open = false } },
        ) { DatePicker(state) }
    }
}

@Composable
fun RowScope.Grow() = Spacer(Modifier.weight(1f))
