package com.example.expense_tracker_app.ui

import android.net.Uri
import android.util.Patterns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.expense_tracker_app.MainActivity
import com.example.expense_tracker_app.data.User

private enum class AuthMode { LOGIN, SIGN_UP, RESTORE, FORGOT }

const val MIN_PASSWORD = 8

/** The landscape on top and a cream sheet with the form below. */
@Composable
fun ScenicForm(title: String, line: String, content: @Composable ColumnScope.() -> Unit) = Box(Modifier.fillMaxSize().background(Cream)) {
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState())) {
        Box {
            HomeScene(.75f, "Mountains under a morning sun")
            Column(Modifier.padding(start = 24.dp, end = 24.dp, top = topInset() + 28.dp)) {
                Text(title, Modifier.semantics { heading() }, style = Type.title)
                Text(line, Modifier.fillMaxWidth(.62f), style = Type.body)
            }
            Column(
                Modifier.padding(top = topInset() + units(300)).fillMaxWidth().background(Cream, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .padding(horizontal = 20.dp, vertical = 22.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp), content = content,
            )
        }
    }
}

@Composable
fun AuthScreens(vm: AppViewModel, activity: MainActivity) {
    var mode by rememberSaveable { mutableStateOf(if (vm.app.users.hasUsers) AuthMode.LOGIN else AuthMode.SIGN_UP) }
    var name by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var file by remember { mutableStateOf<Uri?>(null) }
    val pick = rememberLauncherForActivityResult(OpenBackup()) { if (it != null) { file = it; error = null } }
    fun go(to: AuthMode) { mode = to; error = null; password = ""; again = "" }
    fun badNewPassword() = when {
        password.length < MIN_PASSWORD -> "Use at least $MIN_PASSWORD characters."
        password != again -> "The two passwords are not the same."
        else -> null
    }
    BackHandler(mode == AuthMode.RESTORE || mode == AuthMode.FORGOT) { go(AuthMode.LOGIN) }

    @Composable fun EmailField() = Field("Email", email, { email = it; error = null }, keyboard = KeyboardType.Email)
    @Composable fun PasswordField(label: String = "Password") = Field(label, password, { password = it; error = null }, password = true)
    @Composable fun Problem() { error?.let { Text(it, style = Type.small, color = More) } }

    when (mode) {
        AuthMode.LOGIN -> ScenicForm("Welcome back", "See what is safe to spend today.") {
            EmailField(); PasswordField(); Problem()
            PrimaryButton(if (vm.busy) "Checking…" else "Log in", Modifier.fillMaxWidth(), !vm.busy && email.isNotBlank() && password.isNotEmpty()) { vm.login(email, password) { error = it } }
            QuietButton("Create an account", Modifier.fillMaxWidth()) { go(AuthMode.SIGN_UP) }
            QuietButton("Restore from a backup file", Modifier.fillMaxWidth()) { go(AuthMode.RESTORE) }
            QuietButton("Forgot password?", Modifier.fillMaxWidth()) { go(AuthMode.FORGOT) }
        }

        AuthMode.SIGN_UP -> ScenicForm("Create account", "Your account and your money data stay on this phone.") {
            Field("Your name", name, { name = it; error = null }, capitalize = KeyboardCapitalization.Words)
            EmailField(); PasswordField()
            Field("Password again", again, { again = it; error = null }, password = true)
            Text("This password also opens your backups. Nobody can recover it for you, so choose one you will remember.", style = Type.caption, color = Muted)
            Problem()
            PrimaryButton(if (vm.busy) "Creating…" else "Sign up", Modifier.fillMaxWidth(), !vm.busy) {
                error = when {
                    name.isBlank() -> "Enter your name."
                    !Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches() -> "Enter a valid email."
                    else -> badNewPassword()
                }
                if (error == null) vm.signUp(name, email, password) { error = it }
            }
            QuietButton("I already have an account", Modifier.fillMaxWidth()) { go(AuthMode.LOGIN) }
            QuietButton("Restore from a backup file", Modifier.fillMaxWidth()) { go(AuthMode.RESTORE) }
        }

        AuthMode.RESTORE -> ScenicForm("Bring back your data", "Use a backup made before the app was removed.") {
            Text("1. Choose the file. Automatic backups are in Downloads, in the folder “Expense Tracker”.", style = Type.small)
            QuietButton(if (file == null) "Choose backup file" else "File chosen. Choose another", Modifier.fillMaxWidth()) { pick.launch(arrayOf("*/*")) }
            Text("2. Enter the password you used when it was made.", style = Type.small)
            PasswordField(); Problem()
            PrimaryButton(if (vm.busy) "Restoring…" else "Restore", Modifier.fillMaxWidth(), !vm.busy && file != null && password.isNotEmpty()) { vm.restoreAtLogin(file!!, password) { error = it } }
            QuietButton("Back to login", Modifier.fillMaxWidth()) { go(AuthMode.LOGIN) }
        }

        AuthMode.FORGOT -> ScenicForm("New password", "Confirm it is you with this phone’s own lock.") {
            EmailField(); PasswordField("New password")
            Field("New password again", again, { again = it; error = null }, password = true)
            Text("Backup files made earlier still open only with the old password.", style = Type.caption, color = Muted)
            Problem()
            PrimaryButton("Confirm and save", Modifier.fillMaxWidth(), !vm.busy && email.isNotBlank()) {
                error = if (!activity.canUsePhoneLock()) "Set a screen lock on this phone first. It is the only way to confirm it is you." else badNewPassword()
                if (error == null) activity.askPhoneLock("Confirm it is you") {
                    vm.work<User>({ error = it }, vm::enter) {
                        val user = checkNotNull(vm.app.users.findByEmail(email)) { "There is no account with this email on this phone." }
                        vm.app.users.setPassword(user, password)
                        user
                    }
                }
            }
            QuietButton("Back to login", Modifier.fillMaxWidth()) { go(AuthMode.LOGIN) }
        }
    }
}

@Composable
fun LockScreen(vm: AppViewModel, activity: MainActivity, user: User) {
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val phoneLock = remember { activity.canUsePhoneLock() }
    fun ask() = activity.askPhoneLock("Unlock Expense Tracker") { vm.locked = false }
    LaunchedEffect(Unit) { if (phoneLock) ask() }
    ScenicForm("Hello, ${user.name.substringBefore(' ')}", "Unlock to see your money.") {
        if (phoneLock) {
            PrimaryButton("Unlock with fingerprint or screen lock", Modifier.fillMaxWidth()) { ask() }
            Text("or", Modifier.align(Alignment.CenterHorizontally), style = Type.caption, color = Muted, textAlign = TextAlign.Center)
        }
        Field("Password", password, { password = it; error = null }, password = true, error = error)
        PrimaryButton(if (vm.busy) "Checking…" else "Unlock", Modifier.fillMaxWidth(), !vm.busy && password.isNotEmpty()) {
            vm.work({ error = it }, { _: Unit -> vm.locked = false }) { check(vm.app.users.checkPassword(user, password)) { "The password is not right." } }
        }
        QuietButton("Log out", Modifier.fillMaxWidth(), onClick = vm::logout)
    }
}
