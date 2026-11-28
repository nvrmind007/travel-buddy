package com.travelmate.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.travelmate.app.cloud.AccountManager
import com.travelmate.app.ui.theme.AppCard
import com.travelmate.app.ui.theme.HintText
import com.travelmate.app.ui.theme.ScreenHeader
import kotlinx.coroutines.launch

private val Gold = Color(0xFFD8B768)
private val Ink = Color(0xFF1A1405)

private enum class Mode { SIGN_UP, SIGN_IN, FORGOT }

@Composable
private fun GoldBtn(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text(text) }
}

/**
 * Create account / sign in / forgot password / verify email.
 * [onDone] is called when the person is signed in and verified (or has nothing more to do). [onSkip] adds a
 * "Continue without an account" button (guest mode); it is hidden when [requireAccount] is true or [onSkip] is null.
 * With requireAccount = true and no internet the screen asks to connect once.
 */
@Composable
fun AccountScreen(onDone: () -> Unit, onSkip: (() -> Unit)? = null, requireAccount: Boolean = false) {
    val ctx = LocalContext.current
    val am = remember { AccountManager.get(ctx) }
    val state by am.state.collectAsState()
    val online by rememberOnline()
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(Mode.SIGN_UP) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var terms by remember { mutableStateOf(false) }
    var privacy by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var isError by remember { mutableStateOf(false) }

    fun run(block: suspend () -> com.travelmate.app.cloud.CloudResult) {
        if (busy) return
        scope.launch {
            busy = true
            val r = block()
            message = r.message; isError = !r.ok
            busy = false
        }
    }

    LaunchedEffect(state.signedIn, state.verified) { if (state.signedIn && state.verified) onDone() }
    val skip = if (requireAccount) null else onSkip

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenHeader("XPLORE account", "Free. Sync, trips from XPLORE and member benefits")

        if (!am.available) {
            AppCard {
                Text("Accounts are not switched on in this version of the app yet. Everything else works as normal.")
                if (onSkip != null || skip != null) GoldBtn("Continue") { (onSkip ?: onDone)() }
            }
            return@Column
        }

        // verify email
        if (state.signedIn && !state.verified) {
            AppCard(title = "Verify your email") {
                Text("We sent a link to ${state.email}. Tap it, then press the button below.")
                GoldBtn(if (busy) "Checking..." else "I verified my email", !busy) { run { am.refresh() } }
                OutlinedButton(onClick = { run { am.sendVerification() } }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("Send the link again") }
                TextButton(onClick = { scope.launch { am.signOut(); message = ""; mode = Mode.SIGN_IN } }) { Text("Use a different email", color = Gold) }
            }
            Msg(message, isError)
            return@Column
        }

        // needs internet once
        if (requireAccount && !online && !state.signedIn) {
            AppCard(title = "Connect to the internet once") {
                Text("Connect to the internet once to create your account. After that the app works offline as before.", style = MaterialTheme.typography.bodyMedium)
                HintText("This screen will continue by itself when you are online.")
            }
            return@Column
        }

        AppCard(title = "What an account adds") {
            Text("Sync your trips between phones, receive trips from XPLORE, member benefits, news and updates, and your enquiry history.", style = MaterialTheme.typography.bodyMedium)
            HintText("Your password goes straight to the secure sign-in service and is never stored by this app. Your notes, documents and trips stay on your phone.")
        }

        AppCard(title = when (mode) { Mode.SIGN_UP -> "Create your account"; Mode.SIGN_IN -> "Sign in"; Mode.FORGOT -> "Reset your password" }) {
            if (mode == Mode.SIGN_UP) OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            if (mode != Mode.FORGOT) OutlinedTextField(password, { password = it }, label = { Text(if (mode == Mode.SIGN_UP) "Password (at least 8 characters)" else "Password") },
                singleLine = true, visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
            if (mode == Mode.SIGN_UP) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(terms, { terms = it }, colors = CheckboxDefaults.colors(checkedColor = Gold, checkmarkColor = Ink))
                    Text("I accept the Terms of Use", style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(privacy, { privacy = it }, colors = CheckboxDefaults.colors(checkedColor = Gold, checkmarkColor = Ink))
                    Text("I accept the Privacy Policy", style = MaterialTheme.typography.bodyMedium)
                }
            }
            when (mode) {
                Mode.SIGN_UP -> GoldBtn(if (busy) "Please wait..." else "Create account", !busy) { run { am.signUp(name, email, password, terms, privacy) } }
                Mode.SIGN_IN -> GoldBtn(if (busy) "Please wait..." else "Sign in", !busy) { run { am.signIn(email, password) } }
                Mode.FORGOT -> GoldBtn(if (busy) "Please wait..." else "Send reset link", !busy) { run { am.resetPassword(email) } }
            }
            Msg(message, isError)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (mode != Mode.SIGN_UP) TextButton(onClick = { mode = Mode.SIGN_UP; message = "" }) { Text("Create account", color = Gold) }
                if (mode != Mode.SIGN_IN) TextButton(onClick = { mode = Mode.SIGN_IN; message = "" }) { Text("I have an account", color = Gold) }
                if (mode == Mode.SIGN_IN) TextButton(onClick = { mode = Mode.FORGOT; message = "" }) { Text("Forgot password?", color = Gold) }
            }
        }

        if (skip != null) {
            TextButton(onClick = skip, modifier = Modifier.fillMaxWidth()) { Text("Continue without an account", color = Gold) }
            HintText("Without an account the app works fully offline with Explorer limits. Nothing is sent to the cloud.")
        }
    }
}

@Composable
private fun Msg(text: String, error: Boolean) {
    if (text.isNotBlank()) Text(text, style = MaterialTheme.typography.bodyMedium, color = if (error) Color(0xFFFF8A80) else Gold)
}

/**
 * Small card for More or Membership: who is signed in, verified or not, sign out, delete my account.
 * [onOpenAccount] opens AccountScreen (for guests: "Create free account"; for unverified: "Verify email").
 */
@Composable
fun AccountStatusCard(onOpenAccount: () -> Unit = {}) {
    val ctx = LocalContext.current
    val am = remember { AccountManager.get(ctx) }
    val state by am.state.collectAsState()
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    AppCard(title = "XPLORE account") {
        if (!am.available) {
            Text("Accounts are not switched on in this version of the app yet.", style = MaterialTheme.typography.bodyMedium)
            return@AppCard
        }
        if (!state.signedIn) {
            Text("You are using the app as a guest. Everything works offline.", style = MaterialTheme.typography.bodyMedium)
            HintText("A free account adds sync, trips from XPLORE, member benefits, news and enquiry history.")
            Button(onClick = onOpenAccount, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Create free account") }
            return@AppCard
        }
        Text("Signed in as ${state.name.ifBlank { state.email }}", fontWeight = FontWeight.SemiBold)
        Text(state.email, style = MaterialTheme.typography.bodySmall)
        Text(if (state.verified) "Email verified" else "Email not verified yet", color = if (state.verified) Gold else Color(0xFFFF8A80))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!state.verified) Button(onClick = onOpenAccount, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text("Verify email") }
            OutlinedButton(onClick = { scope.launch { busy = true; am.signOut(); busy = false } }, enabled = !busy) { Text("Sign out") }
        }
        TextButton(onClick = { confirmDelete = !confirmDelete; message = "" }) { Text("Delete my account", color = Gold) }
        if (confirmDelete) {
            Text("This deletes your account and your cloud data. Trips and notes already on this phone stay. Enter your password to confirm.", style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(password, { password = it }, label = { Text("Password") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(), modifier = Modifier.fillMaxWidth())
            Button(enabled = !busy, onClick = {
                scope.launch {
                    busy = true
                    val r = am.deleteAccount(password)
                    message = r.message; if (r.ok) { confirmDelete = false; password = "" }
                    busy = false
                }
            }, colors = ButtonDefaults.buttonColors(containerColor = Gold, contentColor = Ink)) { Text(if (busy) "Deleting..." else "Delete now") }
        }
        if (message.isNotBlank()) HintText(message)
    }
}
