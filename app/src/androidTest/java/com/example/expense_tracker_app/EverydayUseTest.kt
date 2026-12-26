package com.example.expense_tracker_app

import android.content.Intent
import android.graphics.Point
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.example.expense_tracker_app.data.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File

/**
 * Walks through the real app: sign up, set up, record a day, log out and in, and bring a backup back.
 * It uses its own test user, replaced at the start of each run, and leaves other users alone.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class EverydayUseTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext.applicationContext as LedgerApp
    private val shots = File(app.getExternalFilesDir(null), "shots").apply { mkdirs() }

    private fun shot(name: String) { device.waitForIdle(1500); Thread.sleep(600); device.takeScreenshot(File(shots, "$name.png"), .45f, 90) }
    private fun find(s: BySelector, what: String): UiObject2 {
        device.wait(Until.findObject(s), 5_000)?.let { return it }
        repeat(2) { up(); device.wait(Until.findObject(s), 700)?.let { return it } }
        shot("failed_" + what.filter(Char::isLetter)); throw AssertionError("Not on screen: $what")
    }
    private fun see(text: String) = find(By.textContains(text), text)
    private fun tap(text: String) { find(By.text(text), text).click(); device.waitForIdle(1000) }
    private fun tapIcon(description: String) { find(By.desc(description), description).click(); device.waitForIdle(1000) }
    private fun up() { device.swipe(arrayOf(Point(540, 1650), Point(540, 700), Point(540, 700)), 12); device.waitForIdle(600) }
    private fun type(label: String, value: String) {
        find(By.text(label), label)
        // A category button can carry the same word, so take the match that sits inside a text box.
        fun box() = device.findObjects(By.text(label)).firstNotNullOfOrNull { l -> generateSequence(l) { it.parent }.firstOrNull { it.className == "android.widget.EditText" } }
        val box = box() ?: run { up(); box() } ?: run { shot("failed_box"); throw AssertionError("No text box: $label") }
        box.text = value; device.waitForIdle(500)
    }

    private fun open() {
        app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.wait(Until.hasObject(By.pkg(app.packageName).depth(0)), 10_000)
    }

    private val user get() = app.users.findByEmail(EMAIL)
    private fun data() = runBlocking { app.repo(user!!).snapshot() }

    @Test fun a_signUpAndSetUp() {
        listOf("READ_SMS", "RECEIVE_SMS", "POST_NOTIFICATIONS").forEach { runCatching { instrumentation.uiAutomation.grantRuntimePermission(app.packageName, "android.permission.$it") } }
        user?.let(app::deleteUser)
        app.users.logout()
        open()
        if (device.wait(Until.hasObject(By.text("Create an account")), 2_000)) tap("Create an account")
        type("Your name", "Asha Rao"); type("Email", EMAIL); type("Password", "short"); type("Password again", "short")
        tap("Sign up"); see("at least 8 characters")
        type("Password", PASSWORD); type("Password again", PASSWORD)
        shot("1_signup")
        tap("Sign up")
        see("Step 1 of 4"); shot("2_sms")
        tap("Allow SMS access")
        see("Step 2 of 4"); shot("3_accounts")
        if (device.hasObject(By.text("Add it"))) tap("Add it") else { tap("Add an account, card or cash"); type("Bank or app name", "HDFC"); type("Last 4 digits", "1234") }
        type("Balance now", "41360"); shot("4_account"); tap("Save")
        tap("Continue"); see("Step 3 of 4")
        tap("No fixed date")
        tap("Add EMI or bill"); type("Name", "Bike loan EMI"); type("Amount each month", "4500"); tap("Choose date"); tap("OK"); type("Months left", "14"); shot("5_emi"); tap("Save")
        tap("Add a goal"); type("What is it for?", "Ladakh trip"); type("How much do you need?", "60000"); shot("6_goal"); up(); tap("Save")
        see("Ladakh trip"); shot("7_plan_step"); up(); tap("Continue"); see("Step 4 of 4"); shot("8_protect")
        tap("See my safe amount"); see("Left to spend today"); shot("9_home")
        val d = data()
        assertEquals(listOf("Bike loan EMI"), d.emis.map { it.lender })
        assertEquals(41_360_00L, d.activeAccounts.single { it.type == AccountType.BANK }.balance)
    }

    @Test fun b_recordADay() {
        open()
        tapIcon("Add a payment"); type("Amount", "2000"); type("Paid to", "Biryani House"); shot("a1_add"); up()
        tap("Split with friends"); type("Friend", "Ravi"); see("Your part is ₹1,000"); shot("a2_split"); up(); tap("Save")
        see("Biryani House"); shot("a3_home")
        val spend = data().transactions.first { it.payee == "Biryani House" }
        assertEquals("Food", data().category(spend.categoryId)?.name)
        assertEquals(39_360_00L, data().activeAccounts.first { it.type == AccountType.BANK }.balance)
        tap("Transactions"); see("Search a name"); shot("a4_transactions")
        tap("Plan"); see("Friends owe you"); shot("a5_plan"); up(); shot("a6_plan2")
        tap("Mark as done".takeIf { device.hasObject(By.text(it)) } ?: "Home")
        if (device.hasObject(By.text("Moved from"))) { shot("a7_aside"); tap("Mark as done"); device.waitForIdle(1000) }
        tap("Insights"); see("so far"); shot("a8_insights")
        tap("Home"); tapIcon("Settings"); see("Protection and backup"); shot("a9_settings"); up(); shot("b1_settings2")
        device.pressBack(); find(By.text("Left to spend today"), "Home").click(); see("Shared over"); shot("b2_safe")
    }

    @Test fun c_logOutAndIn() {
        open(); tapIcon("Settings"); up(); up(); tap("Log out")
        type("Email", EMAIL); type("Password", "wrong password"); tap("Log in"); see("is not right")
        type("Password", PASSWORD); shot("c1_login"); tap("Log in"); see("Left to spend today")
    }

    @Test fun d_backupComesBackOnAnotherPhone() = runBlocking {
        val u = user!!
        assertTrue(app.backups.writeToDownloads(u))
        val uri = android.net.Uri.parse(user!!.backupUri)
        val before = data()
        app.users.logout()
        // Deleting the user leaves the same state as a fresh install: no account, no database, no key.
        app.deleteUser(u)
        assertNull(user)
        assertThrows(BackupException::class.java) { runBlocking { app.backups.read(uri, "not the password") } }
        val content = app.backups.read(uri, PASSWORD)
        val back = app.backups.restoreAccount(content, PASSWORD)
        assertNotEquals(u.id, back.id)
        assertEquals(before, data())
        assertTrue(app.users.checkPassword(back, PASSWORD))
        app.users.login(back)
        open(); see("Left to spend today"); shot("d1_restored")
    }

    @Test fun e_databaseFileIsEncrypted() {
        val file = app.getDatabasePath(AppDatabase.fileName(user!!.id))
        val head = file.inputStream().use { it.readNBytes(16) }.decodeToString()
        assertFalse("The file must not be readable as plain SQLite", head.startsWith("SQLite format"))
    }

    private companion object {
        const val EMAIL = "asha.test@example.com"
        const val PASSWORD = "trek2026ok"
    }
}
