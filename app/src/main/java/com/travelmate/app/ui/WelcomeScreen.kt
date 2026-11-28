package com.travelmate.app.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.travelmate.app.data.AppDb
import com.travelmate.app.group.GroupRepo
import kotlinx.coroutines.launch

/** Remembers that the welcome page was answered or skipped, so it never nags. Kept apart from the encrypted data on purpose: it holds no personal detail. */
object Welcome {
    private const val PREFS = "tm_welcome"
    fun done(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("done", false)
    fun markDone(ctx: Context) { ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("done", true).apply() }

    /** The first word of a name, for "Good morning, Ninad". */
    fun firstName(full: String?): String = full?.trim()?.split(Regex("\\s+"))?.firstOrNull().orEmpty()
}

/**
 * The first page a new user sees. It asks who they are once, the way other apps do, instead of hiding it in settings.
 * Name is enough to continue; phone and email are optional. "Skip for now" is always possible.
 */
@Composable
fun WelcomeScreen(db: AppDb, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember(db) { GroupRepo(db) }
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var msg by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Spacer(Modifier.height(24.dp))
        Text("Welcome to TravelMate", style = MaterialTheme.typography.headlineMedium)
        Text("Your travel helper that works with no signal. Tell us who you are, once.", style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(name, { name = it }, label = { Text("Your name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(phone, { phone = it }, label = { Text("Phone (optional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(email, { email = it }, label = { Text("Email (optional)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
        Text(
            "These stay on this phone, in the encrypted database. They are never sent to us. A travel group sees them only if you join one, and you choose what it sees.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (msg.isNotEmpty()) Text(msg, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
        Button(modifier = Modifier.fillMaxWidth(), onClick = {
            scope.launch {
                try { repo.saveProfile(name, phone, email); Welcome.markDone(ctx); onDone() }
                catch (e: Exception) { msg = e.message ?: "Could not save. Please try again." }
            }
        }) { Text("Continue") }
        TextButton(modifier = Modifier.fillMaxWidth(), onClick = { Welcome.markDone(ctx); onDone() }) { Text("Skip for now") }
        Text("You can add or change this later from your name on the Home page.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
