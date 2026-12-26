package app.nearlythere.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.nearlythere.Me
import app.nearlythere.NearlyThere
import app.nearlythere.R
import app.nearlythere.engine.Names

@Composable
fun Welcome(nt: NearlyThere, invited: Boolean) {
    val a = LocalActivity.current!!; val doing = rememberDoing(); val stage = LocalStage.current
    val tamil = LocalConfiguration.current.locales[0].language == "ta"
    var name by rememberSaveable { mutableStateOf("") }
    var adult by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val nameOk = Names.tidy(name).isNotEmpty()
    fun go() { tried = true; if (nameOk && adult) nt.me.start(name) }
    // The first letter of the name lights up on the yellow dot while it is being typed.
    val letter = if (nameOk) firstLetter(name) else ""
    LaunchedEffect(letter) { stage.show(Shot(Act.MEETING, letter)) }

    Page(open = 0.5f, top = {
        TextButton({ if (Me.speak(a, if (tamil) "en" else "ta")) a.recreate() }, Modifier.heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = Color.White)) { Text(if (tamil) "English" else "தமிழ்", style = type.labelLarge) }
    }, over = {
        Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = type.displaySmall, color = Ink.yellow)
        Text(stringResource(R.string.welcome_line), style = type.titleMedium)
    }) {
    // The reason for this app, said by the friend himself.
    Rise(1) { Row(verticalAlignment = Alignment.Bottom) { Face(firstLetter(stringResource(R.string.welcome_joke)), false, 34.dp); Spacer(Modifier.width(8.dp)); Surface(shape = Bubble, color = colours.card, border = androidx.compose.foundation.BorderStroke(1.dp, colours.outlineVariant)) { Text(stringResource(R.string.welcome_joke), Modifier.padding(16.dp, 11.dp), style = type.bodyLarge) } } }
    Spacer(Modifier.height(16.dp))
    if (invited) Note(stringResource(R.string.invited_note), pic = R.drawable.i_pin, strong = true)
    OutlinedTextField(
        name, { if (it.length <= 200) name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name_label)) }, singleLine = true, shape = RoundedCornerShape(20.dp), colors = fieldColours(), textStyle = type.titleLarge,
        isError = tried && !nameOk, supportingText = if (tried && !nameOk) ({ Text(stringResource(R.string.name_needed)) }) else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }),
    )
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(adult, role = Role.Checkbox) { adult = it }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(adult, null); Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.adult_label), style = MaterialTheme.typography.bodyLarge)
    }
    if (tried && !adult) Text(stringResource(R.string.adult_needed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(16.dp))
    Big(stringResource(R.string.go_on), onClick = ::go)
    Spacer(Modifier.height(8.dp))
    Quiet(stringResource(R.string.google_button), pic = R.drawable.i_person, enabled = !doing.busy) {
        if (!adult) tried = true else doing { nt.cloud.google(a)?.let { g -> nt.session.signedIn(); Names.tidy(name).ifEmpty { Names.tidy(g) }.takeIf { it.isNotEmpty() }?.let(nt.me::start) ?: run { tried = true } } }
    }
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.privacy_line), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
}
