package app.nearlythere.ui

import androidx.activity.compose.LocalActivity
import android.app.Activity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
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

@Composable
fun Welcome(nt: NearlyThere, invited: Boolean) = Page {
    val a = LocalActivity.current!!; val doing = rememberDoing()
    val tamil = LocalContext.current.resources.configuration.locales[0].language == "ta"
    var name by rememberSaveable { mutableStateOf("") }
    var adult by rememberSaveable { mutableStateOf(false) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val nameOk = Me.tidy(name).isNotEmpty()
    fun go() { tried = true; if (nameOk && adult) nt.me.start(name) }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(painterResource(R.drawable.ic_mark), null, Modifier.size(88.dp).clip(RoundedCornerShape(24.dp)).background(Ink.yellow).scale(1.5f))
        Spacer(Modifier.weight(1f))
        TextButton({ if (Me.speak(a, if (tamil) "en" else "ta")) a.recreate() }, Modifier.heightIn(min = 48.dp)) { Text(if (tamil) "English" else "தமிழ்", style = MaterialTheme.typography.labelLarge) }
    }
    Spacer(Modifier.height(20.dp))
    Text(stringResource(R.string.app_name), Modifier.semantics { heading() }, style = MaterialTheme.typography.displaySmall)
    Text(stringResource(R.string.welcome_line), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(16.dp))
    Surface(shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Text(stringResource(R.string.welcome_joke), Modifier.padding(16.dp, 12.dp), style = MaterialTheme.typography.bodyLarge)
    }
    Spacer(Modifier.height(20.dp))
    if (invited) Note(stringResource(R.string.invited_note), pic = R.drawable.i_pin, strong = true)
    OutlinedTextField(
        name, { if (it.length <= 200) name = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.name_label)) }, singleLine = true, shape = RoundedCornerShape(16.dp),
        isError = tried && !nameOk, supportingText = if (tried && !nameOk) ({ Text(stringResource(R.string.name_needed)) }) else null,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { go() }),
    )
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(adult, role = Role.Checkbox) { adult = it }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(adult, null); Spacer(Modifier.width(12.dp)); Text(stringResource(R.string.adult_label), style = MaterialTheme.typography.bodyLarge)
    }
    if (tried && !adult) Text(stringResource(R.string.adult_needed), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(16.dp))
    Big(stringResource(R.string.go_on), onClick = ::go)
    Spacer(Modifier.height(8.dp))
    Quiet(stringResource(R.string.google_button), enabled = !doing.busy) {
        if (!adult) tried = true else doing { nt.cloud.google(a)?.let { g -> Me.tidy(name).ifEmpty { Me.tidy(g) }.takeIf { it.isNotEmpty() }?.let(nt.me::start) ?: run { tried = true } } }
    }
    Spacer(Modifier.height(16.dp))
    Text(stringResource(R.string.privacy_line), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
