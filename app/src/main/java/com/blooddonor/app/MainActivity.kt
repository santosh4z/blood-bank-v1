@file:OptIn(ExperimentalMaterial3Api::class)

package com.blooddonor.app

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// ================================================================ theme

val Crimson = Color(0xFF9D0B1A)
val Deep = Color(0xFF5C0610)
val Green = Color(0xFF3FA56B)
val Amber = Color(0xFFE69A3C)

private val LightColors = lightColorScheme(
    primary = Crimson, onPrimary = Color.White, secondary = Deep,
    background = Color(0xFFF6F6F8), onBackground = Color(0xFF1B1C20),
    surface = Color.White, onSurface = Color(0xFF1B1C20),
    surfaceVariant = Color(0xFFEFEFF2), onSurfaceVariant = Color(0xFF6B6E76),
    outlineVariant = Color(0xFFE3E4E8),
    primaryContainer = Color(0xFFFCE8EA), onPrimaryContainer = Deep
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFE5484D), onPrimary = Color.White, secondary = Color(0xFFFF8A8F),
    background = Color(0xFF111113), onBackground = Color(0xFFECECEE),
    surface = Color(0xFF1C1C1F), onSurface = Color(0xFFECECEE),
    surfaceVariant = Color(0xFF26262A), onSurfaceVariant = Color(0xFFA0A0A8),
    outlineVariant = Color(0xFF2E2E33),
    primaryContainer = Color(0xFF3A1518), onPrimaryContainer = Color(0xFFFFB3B6)
)

val cs: ColorScheme
    @Composable @ReadOnlyComposable get() = MaterialTheme.colorScheme

// ================================================================ data

val BLOOD_GROUPS = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")
val URGENCY = listOf("Critical", "Urgent", "Normal")
const val DAY = 86_400_000L
const val GAP_DAYS = 90

/** Which recipient groups each donor group can give to. */
val CAN_GIVE = mapOf(
    "O-" to BLOOD_GROUPS,
    "O+" to listOf("O+", "A+", "B+", "AB+"),
    "A-" to listOf("A-", "A+", "AB-", "AB+"),
    "A+" to listOf("A+", "AB+"),
    "B-" to listOf("B-", "B+", "AB-", "AB+"),
    "B+" to listOf("B+", "AB+"),
    "AB-" to listOf("AB-", "AB+"),
    "AB+" to listOf("AB+")
)

fun canGive(donor: String, recipient: String) = CAN_GIVE[donor]?.contains(recipient) == true

data class User(
    val id: String, val name: String, val email: String, val passHash: String, val salt: String,
    val role: String, val city: String, val phone: String, val bloodGroup: String,
    val lastDonation: Long, val available: Boolean, val verified: Boolean, val org: String,
    val photo: String, val joined: Long
) {
    val displayName get() = org.ifBlank { name }
}

data class BloodReq(
    val id: String, val hospitalId: String, val hospitalName: String, val bloodGroup: String,
    val units: Int, val urgency: String, val city: String, val contact: String, val note: String,
    val status: String, val donorId: String, val created: Long, val closed: Long
) {
    val shortId get() = id.take(5).uppercase()
    val active get() = status == "Open" || status == "Accepted"
}

data class Donation(val id: String, val donorId: String, val requestId: String, val date: Long, val hospitalName: String)
data class Notice(val id: String, val userId: String, val msg: String, val time: Long)

fun now() = System.currentTimeMillis()
fun hash(p: String, salt: String): String =
    MessageDigest.getInstance("SHA-256").digest((salt + p).toByteArray()).joinToString("") { "%02x".format(it) }
fun fmt(t: Long): String = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(t))
fun fmtTime(t: Long): String = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(t))
fun urgencyRank(u: String) = URGENCY.indexOf(u).let { if (it < 0) 9 else it }
val reqOrder = compareBy<BloodReq>({ if (it.active) 0 else 1 }, { urgencyRank(it.urgency) }, { -it.created })
fun initials(n: String) = n.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifBlank { "?" }
fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

fun dial(ctx: Context, phone: String) {
    try { ctx.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${phone.trim()}"))) } catch (e: Exception) { toast(ctx, "No dialer app found.") }
}

fun shareText(ctx: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(Intent.EXTRA_TEXT, text) }
    ctx.startActivity(Intent.createChooser(send, "Share via"))
}

fun requestText(r: BloodReq) =
    "${r.urgency.uppercase()} blood request\n" +
        "Blood group: ${r.bloodGroup} (${r.units} unit(s))\n" +
        "Hospital: ${r.hospitalName}, ${r.city}\n" +
        "Contact: ${r.contact}\n" +
        (if (r.note.isNotBlank()) "${r.note}\n" else "") +
        "Shared via BloodLink"

/** Reads a gallery image, fixes rotation, crops it square and shrinks it to a small JPEG (Base64). */
fun encodePhoto(ctx: Context, uri: Uri): String? {
    return try {
        val cr = ctx.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= 320 && bounds.outHeight / (sample * 2) >= 320) sample *= 2
        val raw = cr.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: return null
        val orientation = cr.openInputStream(uri)?.use {
            ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val side = minOf(raw.width, raw.height)
        val square = Bitmap.createBitmap(raw, (raw.width - side) / 2, (raw.height - side) / 2, side, side)
        var small = Bitmap.createScaledBitmap(square, 256, 256, true)
        if (degrees != 0f) small = Bitmap.createBitmap(small, 0, 0, 256, 256, Matrix().apply { postRotate(degrees) }, true)
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 75, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    } catch (e: Exception) {
        null
    }
}

private inline fun JSONArray.eachObj(f: (JSONObject) -> Unit) {
    for (i in 0 until length()) f(getJSONObject(i))
}

// ================================================================ repository (stored on the phone)

class Repo(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("bloodlink3", Context.MODE_PRIVATE)
    val users = mutableStateListOf<User>()
    val requests = mutableStateListOf<BloodReq>()
    val donations = mutableStateListOf<Donation>()
    val notices = mutableStateListOf<Notice>()

    var uid by mutableStateOf<String?>(prefs.getString("session", null))
        private set
    var theme by mutableStateOf(prefs.getString("theme", "System") ?: "System")
        private set
    var sound by mutableStateOf(prefs.getBoolean("sound", true))
        private set
    var seenWelcome by mutableStateOf(prefs.getBoolean("welcome", false))
        private set
    var splashDone by mutableStateOf(false)
        private set

    init {
        Sfx.enabled = sound
        load()
        if (users.none { it.role == "Admin" }) {
            addUser("Administrator", "admin@blood.app", "admin123", "Admin", "Pune", "", "", "", verified = true)
            save()
        }
    }

    private fun newId() = UUID.randomUUID().toString()

    fun updateTheme(t: String) { theme = t; prefs.edit().putString("theme", t).apply() }
    fun updateSound(b: Boolean) { sound = b; Sfx.enabled = b; prefs.edit().putBoolean("sound", b).apply() }
    fun markWelcomeSeen() { seenWelcome = true; prefs.edit().putBoolean("welcome", true).apply() }
    fun finishSplash() { splashDone = true }

    // ---- rules
    fun isEligible(u: User) = u.available && (u.lastDonation == 0L || now() - u.lastDonation >= GAP_DAYS * DAY)
    fun nextEligible(u: User) = u.lastDonation + GAP_DAYS * DAY
    fun matchingDonors(r: BloodReq) = users.filter {
        it.role == "Donor" && it.verified && canGive(it.bloodGroup, r.bloodGroup) &&
            it.city.trim().equals(r.city.trim(), ignoreCase = true) && isEligible(it)
    }

    // ---- accounts
    private fun addUser(
        name: String, email: String, pass: String, role: String, city: String, phone: String,
        bg: String, org: String, verified: Boolean = false, lastDonation: Long = 0L
    ): User {
        val salt = UUID.randomUUID().toString()
        val u = User(
            id = newId(), name = name.trim(), email = email.trim().lowercase(), passHash = hash(pass, salt), salt = salt,
            role = role, city = city.trim(), phone = phone.trim(), bloodGroup = bg, lastDonation = lastDonation,
            available = true, verified = verified, org = org.trim(), photo = "", joined = now()
        )
        users.add(u)
        return u
    }

    fun register(
        name: String, email: String, pass: String, role: String, city: String, phone: String,
        bg: String, org: String, done: (String?) -> Unit
    ) {
        val mail = email.trim().lowercase()
        when {
            name.isBlank() || city.isBlank() || phone.isBlank() -> return done("Fill in name, city and phone.")
            !mail.contains("@") || !mail.contains(".") -> return done("Enter a valid email address.")
            pass.length < 6 -> return done("Password must be at least 6 characters.")
            role == "Hospital" && org.isBlank() -> return done("Enter the hospital name.")
            users.any { it.email == mail } -> return done("An account with this email already exists.")
        }
        val u = addUser(name, mail, pass, role, city, phone, if (role == "Donor") bg else "", if (role == "Hospital") org else "")
        notify(u.id, "Welcome to BloodLink. An admin will verify your account shortly.")
        users.filter { it.role == "Admin" }.forEach { notify(it.id, "New ${role.lowercase()} waiting for verification: ${u.displayName}") }
        save()
        setSession(u.id)
        done(null)
    }

    fun login(email: String, pass: String, done: (String?) -> Unit) {
        val u = users.firstOrNull { it.email == email.trim().lowercase() }?.takeIf { hash(pass, it.salt) == it.passHash }
        if (u == null) done("Email or password is incorrect.") else { setSession(u.id); done(null) }
    }

    fun signOut() = setSession(null)

    private fun setSession(id: String?) { uid = id; prefs.edit().putString("session", id).apply() }

    fun setVerified(id: String, v: Boolean) {
        updateUser(id) { it.copy(verified = v) }
        notify(id, if (v) "Your account has been verified. You can now use all features." else "Your verification was removed by the admin.")
        save()
    }

    fun setAvailable(id: String, v: Boolean) { updateUser(id) { it.copy(available = v) }; save() }
    fun setPhoto(photo: String) { uid?.let { id -> updateUser(id) { it.copy(photo = photo) }; save() } }
    fun updateProfile(id: String, name: String, phone: String, city: String, org: String, bg: String) {
        updateUser(id) { it.copy(name = name.trim(), phone = phone.trim(), city = city.trim(), org = org.trim(), bloodGroup = bg) }
        save()
    }

    // ---- requests
    fun postRequest(h: User, bg: String, units: Int, urgency: String, contact: String, note: String): Int {
        val r = BloodReq(newId(), h.id, h.displayName, bg, units, urgency, h.city, contact.trim(), note.trim(), "Open", "", now(), 0L)
        requests.add(r)
        val matches = matchingDonors(r)
        matches.forEach { notify(it.id, "$urgency: $bg needed at ${r.hospitalName}, ${r.city} ($units unit(s)). Open the app to accept.") }
        notify(h.id, "Request #${r.shortId} posted. ${matches.size} eligible donor(s) alerted.")
        save()
        return matches.size
    }

    fun accept(me: User, r: BloodReq, done: (String?) -> Unit) {
        val cur = requests.firstOrNull { it.id == r.id } ?: return done("Request not found.")
        if (cur.status != "Open") return done("This request is no longer open.")
        if (!me.verified) return done("Your account is not verified yet.")
        if (!isEligible(me)) return done("You can donate again after the 90-day gap.")
        updateReq(r.id) { it.copy(status = "Accepted", donorId = me.id) }
        notify(r.hospitalId, "${me.name} (${me.phone}) accepted your ${r.bloodGroup} request #${r.shortId}.")
        notify(me.id, "You accepted request #${r.shortId} at ${r.hospitalName}. Contact: ${r.contact}")
        save()
        done(null)
    }

    fun fulfil(r: BloodReq) {
        if (r.status != "Accepted") return
        val t = now()
        updateReq(r.id) { it.copy(status = "Fulfilled", closed = t) }
        donations.add(Donation(newId(), r.donorId, r.id, t, r.hospitalName))
        updateUser(r.donorId) { it.copy(lastDonation = t) }
        notify(r.donorId, "Thank you for donating at ${r.hospitalName}. You can donate again from ${fmt(t + GAP_DAYS * DAY)}.")
        notify(r.hospitalId, "Request #${r.shortId} marked fulfilled.")
        save()
    }

    fun cancel(r: BloodReq) {
        if (!r.active) return
        updateReq(r.id) { it.copy(status = "Cancelled", closed = now()) }
        notify(r.donorId, "Request #${r.shortId} at ${r.hospitalName} was cancelled. No need to go.")
        notify(r.hospitalId, "Request #${r.shortId} cancelled.")
        save()
    }

    /** Fills the app with sample people and requests, handy for a demo. */
    fun seedDemo(): Boolean {
        if (users.any { it.email == "rahul@demo.blood" }) return false
        val t = now()
        val d1 = addUser("Rahul Patil", "rahul@demo.blood", "demo123", "Donor", "Pune", "9876500001", "O+", "", true, t - 120 * DAY)
        addUser("Sneha Kulkarni", "sneha@demo.blood", "demo123", "Donor", "Pune", "9876500002", "A+", "", true)
        addUser("Amit Shah", "amit@demo.blood", "demo123", "Donor", "Pune", "9876500003", "B+", "", true)
        addUser("Priya Nair", "priya@demo.blood", "demo123", "Donor", "Pune", "9876500004", "O-", "", true, t - 20 * DAY)
        addUser("Vikram Joshi", "vikram@demo.blood", "demo123", "Donor", "Mumbai", "9876500005", "AB+", "", false)
        val h1 = addUser("Dr. Mehta", "sahyadri@demo.blood", "demo123", "Hospital", "Pune", "9876500101", "", "Sahyadri Hospital", true)
        val h2 = addUser("Dr. Rao", "ruby@demo.blood", "demo123", "Hospital", "Pune", "9876500102", "", "Ruby Hall Clinic", true)
        requests.add(BloodReq(newId(), h1.id, "Sahyadri Hospital", "O+", 2, "Critical", "Pune", "9876500101", "Surgery at 6 PM, Ward 4", "Open", "", t - 30 * 60_000L, 0L))
        requests.add(BloodReq(newId(), h2.id, "Ruby Hall Clinic", "A+", 1, "Urgent", "Pune", "9876500102", "Platelet support needed", "Open", "", t - 3 * 3_600_000L, 0L))
        requests.add(BloodReq(newId(), h2.id, "Ruby Hall Clinic", "B+", 3, "Normal", "Pune", "9876500102", "Planned transfusion tomorrow", "Open", "", t - 8 * 3_600_000L, 0L))
        donations.add(Donation(newId(), d1.id, "", t - 120 * DAY, "Ruby Hall Clinic"))
        save()
        return true
    }

    // ---- helpers
    private fun notify(userId: String, msg: String) {
        if (userId.isNotBlank()) notices.add(Notice(newId(), userId, msg, now()))
    }
    private fun updateUser(id: String, f: (User) -> User) { val i = users.indexOfFirst { it.id == id }; if (i >= 0) users[i] = f(users[i]) }
    private fun updateReq(id: String, f: (BloodReq) -> BloodReq) { val i = requests.indexOfFirst { it.id == id }; if (i >= 0) requests[i] = f(requests[i]) }

    // ---- storage (JSON in SharedPreferences)
    private fun save() {
        val o = JSONObject()
        o.put("users", JSONArray().apply {
            users.forEach { u ->
                put(JSONObject().put("id", u.id).put("name", u.name).put("email", u.email).put("hash", u.passHash)
                    .put("salt", u.salt).put("role", u.role).put("city", u.city).put("phone", u.phone)
                    .put("bg", u.bloodGroup).put("last", u.lastDonation).put("avail", u.available)
                    .put("verified", u.verified).put("org", u.org).put("photo", u.photo).put("joined", u.joined))
            }
        })
        o.put("requests", JSONArray().apply {
            requests.forEach { r ->
                put(JSONObject().put("id", r.id).put("hid", r.hospitalId).put("hname", r.hospitalName).put("bg", r.bloodGroup)
                    .put("units", r.units).put("urg", r.urgency).put("city", r.city).put("contact", r.contact)
                    .put("note", r.note).put("status", r.status).put("donor", r.donorId).put("created", r.created)
                    .put("closed", r.closed))
            }
        })
        o.put("donations", JSONArray().apply {
            donations.forEach { d ->
                put(JSONObject().put("id", d.id).put("donor", d.donorId).put("req", d.requestId).put("date", d.date).put("hname", d.hospitalName))
            }
        })
        o.put("notices", JSONArray().apply {
            notices.forEach { n -> put(JSONObject().put("id", n.id).put("uid", n.userId).put("msg", n.msg).put("time", n.time)) }
        })
        prefs.edit().putString("db", o.toString()).apply()
    }

    private fun load() {
        val raw = prefs.getString("db", null) ?: return
        val o = try { JSONObject(raw) } catch (e: Exception) { return }
        o.optJSONArray("users")?.eachObj {
            users.add(User(it.optString("id"), it.optString("name"), it.optString("email"), it.optString("hash"),
                it.optString("salt"), it.optString("role"), it.optString("city"), it.optString("phone"),
                it.optString("bg"), it.optLong("last"), it.optBoolean("avail", true), it.optBoolean("verified"),
                it.optString("org"), it.optString("photo"), it.optLong("joined")))
        }
        o.optJSONArray("requests")?.eachObj {
            requests.add(BloodReq(it.optString("id"), it.optString("hid"), it.optString("hname"), it.optString("bg"),
                it.optInt("units", 1), it.optString("urg"), it.optString("city"), it.optString("contact"),
                it.optString("note"), it.optString("status"), it.optString("donor"), it.optLong("created"), it.optLong("closed")))
        }
        o.optJSONArray("donations")?.eachObj {
            donations.add(Donation(it.optString("id"), it.optString("donor"), it.optString("req"), it.optLong("date"), it.optString("hname")))
        }
        o.optJSONArray("notices")?.eachObj {
            notices.add(Notice(it.optString("id"), it.optString("uid"), it.optString("msg"), it.optLong("time")))
        }
    }
}

object RepoHolder { var repo: Repo? = null }

// ================================================================ activity

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repo = RepoHolder.repo ?: Repo(applicationContext).also { RepoHolder.repo = it }
        setContent {
            val dark = when (repo.theme) { "Dark" -> true; "Light" -> false; else -> isSystemInDarkTheme() }
            val colors = if (dark) DarkColors else LightColors
            val view = LocalView.current
            val loggedOut = repo.uid == null || !repo.splashDone
            SideEffect {
                window.statusBarColor = if (loggedOut) 0xFF5C0610.toInt() else colors.background.toArgb()
                window.navigationBarColor = colors.surface.toArgb()
                val ctrl = WindowCompat.getInsetsController(window, view)
                ctrl.isAppearanceLightStatusBars = !dark && !loggedOut
                ctrl.isAppearanceLightNavigationBars = !dark
            }
            MaterialTheme(colorScheme = colors) {
                Surface(Modifier.fillMaxSize(), color = colors.background) { App(repo) }
            }
        }
    }
}

@Composable
fun App(repo: Repo) {
    val me = repo.users.firstOrNull { it.id == repo.uid }
    val stage = when {
        !repo.splashDone -> 0
        me == null && !repo.seenWelcome -> 1
        me == null -> 2
        else -> 3
    }
    Crossfade(targetState = stage, label = "stage") { s ->
        when (s) {
            0 -> SplashScreen { repo.finishSplash() }
            1 -> WelcomeScreen { repo.markWelcomeSeen() }
            2 -> AuthScreen(repo)
            else -> if (me != null) HomeScreen(repo, me)
        }
    }
}

// ================================================================ auth

@Composable
fun TrustChip(icon: ImageVector, text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(50)).background(cs.primaryContainer).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, null, tint = cs.primary, modifier = Modifier.size(14.dp))
        Spacer(Modifier.width(5.dp))
        Text(text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = cs.onPrimaryContainer, maxLines = 1)
    }
}

@Composable
fun AuthScreen(repo: Repo) {
    val ctx = LocalContext.current
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var pass by remember { mutableStateOf("") }
    var city by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var org by remember { mutableStateOf("") }
    var role by remember { mutableStateOf("Donor") }
    var bg by remember { mutableStateOf("O+") }
    val done: (String?) -> Unit = { err -> if (err != null) { toast(ctx, err); Sfx.error() } else Sfx.success() }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(Modifier.fillMaxWidth()) {
            CuteLoginHero()
            Column(
                Modifier.fillMaxWidth().padding(top = 302.dp)
                    .clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp))
                    .background(cs.background).padding(24.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrustChip(Icons.Filled.CheckCircle, "Verified", Modifier.weight(1f))
                    TrustChip(Icons.Filled.Notifications, "Live alerts", Modifier.weight(1f))
                    TrustChip(Icons.Filled.Favorite, "Safe gap", Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(cs.surfaceVariant).padding(4.dp)) {
                    Seg("Sign in", !register, Modifier.weight(1f)) { register = false }
                    Seg("Create account", register, Modifier.weight(1f)) { register = true }
                }
                Spacer(Modifier.height(16.dp))
                if (register) {
                    Field("Full name", name, { name = it })
                    Label("I am registering as")
                    ChoiceRow(listOf("Donor", "Hospital"), role, perRow = 2) { role = it }
                    if (role == "Hospital") Field("Hospital name", org, { org = it })
                    if (role == "Donor") {
                        Label("Blood group")
                        ChoiceRow(BLOOD_GROUPS, bg) { bg = it }
                    }
                    Field("City", city, { city = it })
                    Field("Phone", phone, { phone = it }, KeyboardType.Phone)
                }
                Field("Email", email, { email = it }, KeyboardType.Email)
                Field("Password", pass, { pass = it }, KeyboardType.Password, password = true)
                Spacer(Modifier.height(14.dp))
                MainButton(if (register) "Create account" else "Sign in") {
                    if (register) repo.register(name, email, pass, role, city, phone, bg, org, done)
                    else repo.login(email, pass, done)
                }
                if (!register) {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        "Admin demo login: admin@blood.app / admin123",
                        Modifier.fillMaxWidth(), color = cs.onSurfaceVariant, fontSize = 13.sp, textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

// ================================================================ home + navigation

@Composable
fun HomeScreen(repo: Repo, me: User) {
    val total = repo.notices.count { it.userId == me.id }
    var seen by remember(me.id) { mutableIntStateOf(total) }
    val unread = (total - seen).coerceAtLeast(0)
    val tabs: List<Pair<String, ImageVector>> = when (me.role) {
        "Admin" -> listOf("Overview" to Icons.Filled.Home, "Members" to Icons.Filled.Person, "Requests" to Icons.Filled.Favorite, "Profile" to Icons.Filled.AccountCircle)
        "Hospital" -> listOf("Requests" to Icons.Filled.Favorite, "New" to Icons.Filled.Add, "Alerts" to Icons.Filled.Notifications, "Profile" to Icons.Filled.AccountCircle)
        else -> listOf("Requests" to Icons.Filled.Favorite, "Alerts" to Icons.Filled.Notifications, "Profile" to Icons.Filled.AccountCircle)
    }
    var tab by remember(me.id) { mutableIntStateOf(0) }
    val current = tabs[tab].first
    LaunchedEffect(current, total) { if (current == "Alerts") seen = total }

    Scaffold(
        containerColor = cs.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(current, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                        Text("${me.displayName}, ${me.role.lowercase()}", fontSize = 13.sp, color = cs.onSurfaceVariant)
                    }
                },
                actions = {
                    Box(Modifier.padding(end = 12.dp).clip(CircleShape).clickable { tab = tabs.lastIndex }) { Avatar(me, 38.dp) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.background, titleContentColor = cs.onBackground)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = cs.surface) {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { if (tab != i) Sfx.tap(); tab = i },
                        icon = {
                            if (label == "Alerts" && unread > 0) BadgedBox(badge = { Badge { Text("${minOf(unread, 99)}") } }) { Icon(icon, label) }
                            else Icon(icon, label)
                        },
                        label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = cs.primaryContainer, selectedIconColor = cs.primary,
                            selectedTextColor = cs.primary, unselectedIconColor = cs.onSurfaceVariant,
                            unselectedTextColor = cs.onSurfaceVariant
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            Crossfade(targetState = current, label = "tab") { page ->
            when (page) {
                "Overview" -> AdminOverview(repo)
                "Members" -> MembersScreen(repo)
                "Requests" -> when (me.role) {
                    "Admin" -> AllRequests(repo)
                    "Hospital" -> HospitalRequests(repo, me) { tab = tabs.indexOfFirst { it.first == "New" } }
                    else -> DonorRequests(repo, me)
                }
                "New" -> NewRequest(repo, me) { tab = 0 }
                "Alerts" -> Alerts(repo, me)
                else -> ProfileScreen(repo, me)
            }
            }
        }
    }
}

// ================================================================ donor

val TIPS = listOf(
    "One donation can help save up to 3 lives.",
    "Drink plenty of water and eat well before you donate.",
    "Giving blood takes about 10 minutes. The whole visit is usually under an hour.",
    "O- is the universal donor type, vital in emergencies.",
    "Your body replaces the plasma within 24 hours and red cells within weeks.",
    "Whole-blood donors should wait at least 3 months between donations."
)

fun greeting(): String {
    val h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
}

@Composable
fun GreetingHeader(name: String) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp)) {
        Text("${greeting()},", color = cs.onSurfaceVariant, fontSize = 15.sp)
        Text(name, color = cs.onBackground, fontSize = 30.sp, fontWeight = FontWeight.Black, letterSpacing = (-0.5).sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun CriticalStrip(count: Int) {
    val t = rememberInfiniteTransition(label = "critical")
    val a by t.animateFloat(0.10f, 0.28f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "a")
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp))
            .background(Color(0xFFE5484D).copy(alpha = a)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Warning, null, tint = Color(0xFFE5484D))
        Spacer(Modifier.width(10.dp))
        Text("$count critical request(s) can use your blood right now.", color = cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

@Composable
fun TipCard() {
    val tip = TIPS[((now() / DAY) % TIPS.size).toInt()]
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(20.dp))
            .background(cs.surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        CuteDrop(34.dp)
        Spacer(Modifier.width(12.dp))
        Column {
            Text("Did you know?", fontWeight = FontWeight.SemiBold, color = cs.primary, fontSize = 13.sp)
            Text(tip, fontSize = 14.sp, color = cs.onSurface)
        }
    }
}

@Composable
fun DonorRequests(repo: Repo, me: User) {
    val ctx = LocalContext.current
    val mine = repo.requests.filter { it.donorId == me.id && it.status == "Accepted" }
    val open = repo.requests
        .filter { it.status == "Open" && canGive(me.bloodGroup, it.bloodGroup) && it.city.trim().equals(me.city.trim(), true) }
        .sortedWith(reqOrder)
    val critical = open.count { it.urgency == "Critical" }
    val given = repo.donations.count { it.donorId == me.id }
    val canAccept = me.verified && repo.isEligible(me)

    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
        item { GreetingHeader(me.name.substringBefore(' ')) }
        item { DonorHero(repo, me) }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Donations", given.toString(), Modifier.weight(1f))
                Stat("Lives helped", (given * 3).toString(), Modifier.weight(1f))
                Stat("Can help now", open.size.toString(), Modifier.weight(1f))
            }
        }
        if (critical > 0) item { CriticalStrip(critical) }
        item { TipCard() }
        if (!me.verified) item { Banner("Your account is waiting for admin verification. You can accept requests once verified.") }
        if (mine.isNotEmpty()) {
            item { SectionTitle("You accepted") }
            items(mine) { r ->
                RequestCard(r, "Hospital contact: ${r.contact}") {
                    Button(onClick = { dial(ctx, r.contact) }, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Filled.Call, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Call hospital")
                    }
                }
            }
        }
        item { SectionTitle("You can help in ${me.city}") }
        if (open.isEmpty()) item { Empty("No open requests match you right now. Check back soon.") }
        items(open) { r ->
            RequestCard(r, if (r.bloodGroup != me.bloodGroup) "Your ${me.bloodGroup} blood is compatible" else null) {
                IconButton(onClick = { shareText(ctx, requestText(r)) }) { Icon(Icons.Filled.Share, "Share", tint = cs.onSurfaceVariant) }
                Button(
                    onClick = {
                        repo.accept(me, r) { err ->
                            if (err == null) Sfx.success() else Sfx.error()
                            toast(ctx, err ?: "Accepted. The hospital has your number.")
                        }
                    },
                    enabled = canAccept, shape = RoundedCornerShape(12.dp)
                ) { Text("Accept") }
            }
        }
    }
}

@Composable
fun DonorHero(repo: Repo, me: User) {
    val eligible = repo.isEligible(me)
    val msLeft = if (me.lastDonation == 0L) 0L else (repo.nextEligible(me) - now()).coerceAtLeast(0L)
    val daysLeft = (msLeft + DAY - 1) / DAY
    val status = when {
        !me.available -> "You're marked unavailable"
        eligible -> "Eligible to donate"
        else -> "Eligible again in $daysLeft day(s)"
    }
    val progress = if (me.lastDonation == 0L) 1f else (1f - msLeft.toFloat() / (GAP_DAYS * DAY)).coerceIn(0f, 1f)
    Box(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Deep, Crimson))).padding(22.dp)
    ) {
        CuteEcg(Color.White.copy(alpha = 0.16f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp))
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Your blood group", color = Color.White.copy(alpha = 0.75f), fontSize = 13.sp)
                    Text(me.bloodGroup, color = Color.White, fontSize = 60.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp)
                    Text(status, color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Switch(
                        checked = me.available, onCheckedChange = { repo.setAvailable(me.id, it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Crimson, checkedTrackColor = Color.White,
                            uncheckedThumbColor = Color.White, uncheckedTrackColor = Color.White.copy(alpha = 0.25f),
                            uncheckedBorderColor = Color.White.copy(alpha = 0.5f)
                        )
                    )
                    Text("Available", color = Color.White, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(14.dp))
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).clip(RoundedCornerShape(3.dp)).background(Color.White))
            }
            Spacer(Modifier.height(6.dp))
            Text("Can give to: ${CAN_GIVE[me.bloodGroup]?.joinToString(", ") ?: ""}", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
        }
    }
}

// ================================================================ hospital

@Composable
fun HospitalRequests(repo: Repo, me: User, onNew: () -> Unit) {
    val ctx = LocalContext.current
    var filter by remember { mutableStateOf("Active") }
    val all = repo.requests.filter { it.hospitalId == me.id }
    val list = all.filter {
        filter == "All" || (filter == "Active" && it.active) || (filter == "Closed" && !it.active)
    }.sortedWith(reqOrder)
    val ready = repo.users.count {
        it.role == "Donor" && it.verified && it.city.trim().equals(me.city.trim(), true) && repo.isEligible(it)
    }

    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
        item { GreetingHeader(me.displayName) }
        item {
            Box(
                Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(Brush.linearGradient(listOf(Deep, Crimson))).padding(22.dp)
            ) {
                CuteEcg(Color.White.copy(alpha = 0.16f), Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp))
                CuteDrop(64.dp, Modifier.align(Alignment.TopEnd))
                Column(Modifier.padding(end = 70.dp)) {
                    Text("$ready", color = Color.White, fontSize = 48.sp, fontWeight = FontWeight.Black, letterSpacing = (-1.5).sp)
                    Text("donor(s) ready in ${me.city}", color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp)
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onNew, enabled = me.verified, shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.White, contentColor = Crimson,
                            disabledContainerColor = Color.White.copy(alpha = 0.4f), disabledContentColor = Color.White
                        )
                    ) {
                        Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp))
                        Text("New blood request", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Waiting", all.count { it.status == "Open" }.toString(), Modifier.weight(1f))
                Stat("Accepted", all.count { it.status == "Accepted" }.toString(), Modifier.weight(1f))
                Stat("Fulfilled", all.count { it.status == "Fulfilled" }.toString(), Modifier.weight(1f))
            }
        }
        if (!me.verified) item { Banner("Your hospital is waiting for admin verification. You can post requests once verified.") }
        item { SectionTitle("Your requests") }
        item { Box(Modifier.padding(horizontal = 16.dp)) { ChoiceRow(listOf("Active", "Closed", "All"), filter, perRow = 3) { filter = it } } }
        if (list.isEmpty()) item { Empty("Nothing here. Tap New blood request to ask for help.") }
        items(list) { r ->
            val donor = repo.users.firstOrNull { it.id == r.donorId }
            val extra = when {
                r.status == "Open" -> "${repo.matchingDonors(r).size} eligible donor(s) match"
                r.status == "Accepted" && donor != null -> "Donor: ${donor.name}, ${donor.phone}"
                r.status == "Fulfilled" && donor != null -> "Donated by ${donor.name}"
                else -> null
            }
            RequestCard(r, extra, donor.takeIf { r.status != "Open" }) {
                if (r.status == "Open") IconButton(onClick = { shareText(ctx, requestText(r)) }) { Icon(Icons.Filled.Share, "Share", tint = cs.primary) }
                if (r.active) OutlinedButton(onClick = { Sfx.tap(); repo.cancel(r) }, shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
                if (r.status == "Accepted" && donor != null) {
                    IconButton(onClick = { dial(ctx, donor.phone) }) { Icon(Icons.Filled.Call, "Call donor", tint = cs.primary) }
                    Button(onClick = { Sfx.success(); repo.fulfil(r); toast(ctx, "Marked fulfilled.") }, shape = RoundedCornerShape(12.dp)) {
                        Text("Fulfilled")
                    }
                }
            }
        }
    }
}

@Composable
fun NewRequest(repo: Repo, me: User, onDone: () -> Unit) {
    val ctx = LocalContext.current
    var bg by remember { mutableStateOf("O+") }
    var units by remember { mutableStateOf("1") }
    var urgency by remember { mutableStateOf("Urgent") }
    var contact by remember { mutableStateOf(me.phone) }
    var note by remember { mutableStateOf("") }

    if (!me.verified) { Banner("Your hospital must be verified by an admin before you can post requests."); return }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
        Text("Posting for ${me.displayName}, ${me.city}", color = cs.onSurfaceVariant, fontSize = 14.sp)
        Label("Blood group needed")
        ChoiceRow(BLOOD_GROUPS, bg) { bg = it }
        Label("Urgency")
        ChoiceRow(URGENCY, urgency, perRow = 3) { urgency = it }
        Field("Units needed", units, { units = it.filter(Char::isDigit).take(2) }, KeyboardType.Number)
        Field("Contact number", contact, { contact = it }, KeyboardType.Phone)
        Field("Note for donors (ward, patient, timing)", note, { note = it }, singleLine = false)
        Spacer(Modifier.height(14.dp))
        MainButton("Post request") {
            val n = units.toIntOrNull() ?: 0
            when {
                n !in 1..20 -> toast(ctx, "Units must be between 1 and 20.")
                contact.isBlank() -> toast(ctx, "Add a contact number.")
                else -> {
                    val alerted = repo.postRequest(me, bg, n, urgency, contact, note)
                    Sfx.success()
                    toast(ctx, "Request posted. $alerted donor(s) alerted.")
                    onDone()
                }
            }
        }
    }
}

// ================================================================ admin

@Composable
fun AdminOverview(repo: Repo) {
    val ctx = LocalContext.current
    val donors = repo.users.filter { it.role == "Donor" }
    val hospitals = repo.users.count { it.role == "Hospital" }
    val pending = repo.users.count { it.role != "Admin" && !it.verified }
    val active = repo.requests.count { it.active }
    val critical = repo.requests.count { it.status == "Open" && it.urgency == "Critical" }
    val fulfilled = repo.requests.filter { it.status == "Fulfilled" }
    val avg = if (fulfilled.isEmpty()) "None yet"
    else String.format(Locale.US, "%.1f hrs", fulfilled.map { (it.closed - it.created) / 3_600_000.0 }.average())
    val maxCount = BLOOD_GROUPS.maxOf { g -> donors.count { it.bloodGroup == g } }.coerceAtLeast(1)

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Donors", donors.size.toString(), Modifier.weight(1f))
                Stat("Hospitals", hospitals.toString(), Modifier.weight(1f))
                Stat("Critical now", critical.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Active requests", active.toString(), Modifier.weight(1f))
                Stat("Fulfilled", fulfilled.size.toString(), Modifier.weight(1f))
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Awaiting verification", pending.toString(), Modifier.weight(1f))
                Stat("Avg. time to fulfil", avg, Modifier.weight(1f))
            }
        }
        item {
            Text("Donors by blood group", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = cs.onBackground, modifier = Modifier.padding(top = 8.dp))
        }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(cs.surface).padding(16.dp)) {
                BLOOD_GROUPS.forEach { g ->
                    val c = donors.count { it.bloodGroup == g }
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(g, Modifier.width(44.dp), fontWeight = FontWeight.SemiBold, color = cs.onSurface)
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(cs.surfaceVariant)) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(c.toFloat() / maxCount).clip(RoundedCornerShape(5.dp)).background(cs.primary))
                        }
                        Text("$c", Modifier.width(36.dp), textAlign = TextAlign.End, color = cs.onSurfaceVariant)
                    }
                }
            }
        }
        item {
            OutlinedButton(
                onClick = {
                    shareText(
                        ctx,
                        "BloodLink summary\nDonors: ${donors.size}\nHospitals: $hospitals\nActive requests: $active\n" +
                            "Fulfilled: ${fulfilled.size}\nAvg. time to fulfil: $avg"
                    )
                },
                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.Share, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Share summary report")
            }
        }
        item {
            OutlinedButton(
                onClick = { toast(ctx, if (repo.seedDemo()) "Demo data added. Password for demo accounts: demo123" else "Demo data is already loaded.") },
                modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(14.dp)
            ) { Text("Load demo data") }
        }
    }
}

@Composable
fun MembersScreen(repo: Repo) {
    val ctx = LocalContext.current
    var filter by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }
    val members = repo.users.filter { it.role != "Admin" }
    val pending = members.filter { !it.verified }.sortedByDescending { it.joined }
    val shown = members.filter {
        it.verified && (filter == "All" || (filter == "Donors" && it.role == "Donor") || (filter == "Hospitals" && it.role == "Hospital")) &&
            (query.isBlank() || it.displayName.contains(query, true) || it.city.contains(query, true) || it.bloodGroup.equals(query.trim(), true))
    }.sortedBy { it.displayName.lowercase() }

    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
        item { SectionTitle("Waiting for verification (${pending.size})") }
        if (pending.isEmpty()) item { Empty("Everyone is verified.") }
        items(pending) { u ->
            UserRow(u) { Button(onClick = { Sfx.success(); repo.setVerified(u.id, true) }, shape = RoundedCornerShape(12.dp)) { Text("Verify") } }
        }
        item { SectionTitle("Verified members") }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Field("Search name, city or blood group", query, { query = it })
                ChoiceRow(listOf("All", "Donors", "Hospitals"), filter, perRow = 3) { filter = it }
            }
        }
        if (shown.isEmpty()) item { Empty("No members found.") }
        items(shown) { u ->
            UserRow(u) {
                IconButton(onClick = { dial(ctx, u.phone) }) { Icon(Icons.Filled.Call, "Call", tint = cs.primary) }
                TextButton(onClick = { repo.setVerified(u.id, false) }) { Text("Revoke", color = cs.onSurfaceVariant) }
            }
        }
    }
}

@Composable
fun UserRow(u: User, trailing: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(20.dp)).background(cs.surface).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Avatar(u, 48.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(u.displayName, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (u.role == "Donor") "Donor ${u.bloodGroup}, ${u.city}" else "Hospital, ${u.city}",
                fontSize = 13.sp, color = cs.onSurfaceVariant
            )
            Text("${u.phone}, joined ${fmt(u.joined)}", fontSize = 12.sp, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing()
    }
}

@Composable
fun AllRequests(repo: Repo) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("Active") }
    val list = repo.requests.filter {
        (filter == "All" || (filter == "Active" && it.active) || (filter == "Closed" && !it.active)) &&
            (query.isBlank() || it.hospitalName.contains(query, true) || it.city.contains(query, true) || it.bloodGroup.equals(query.trim(), true))
    }.sortedWith(reqOrder)
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Field("Search hospital, city or blood group", query, { query = it })
                ChoiceRow(listOf("Active", "Closed", "All"), filter, perRow = 3) { filter = it }
            }
        }
        if (list.isEmpty()) item { Empty("No blood requests found.") }
        items(list) { r ->
            val donor = repo.users.firstOrNull { it.id == r.donorId }
            RequestCard(r, donor?.let { "Donor: ${it.name}, ${it.phone}" }, donor) {
                if (r.active) OutlinedButton(onClick = { repo.cancel(r) }, shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
            }
        }
    }
}

// ================================================================ profile (all roles)

@Composable
fun ProfileScreen(repo: Repo, me: User) {
    val ctx = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            val p = encodePhoto(ctx, uri)
            if (p != null) { repo.setPhoto(p); toast(ctx, "Photo updated.") } else toast(ctx, "Couldn't read that image.")
        }
    }
    val history = repo.donations.filter { it.donorId == me.id }.sortedByDescending { it.date }
    val badges = listOf("First drop" to 1, "Regular" to 3, "Life saver" to 5, "Hero" to 10)

    if (editing) EditProfileDialog(me, { editing = false }) { name, phone, city, org, bg ->
        repo.updateProfile(me.id, name, phone, city, org, bg)
        editing = false
        toast(ctx, "Profile saved.")
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(
                Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(cs.surface).padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.clip(CircleShape).clickable {
                    picker.launch(PickVisualMediaRequest(mediaType = ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) {
                    Avatar(me, 108.dp)
                    Box(
                        Modifier.align(Alignment.BottomEnd).size(34.dp).clip(CircleShape).background(cs.primary),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Edit, "Change photo", tint = Color.White, modifier = Modifier.size(18.dp)) }
                }
                Spacer(Modifier.height(14.dp))
                Text(me.displayName, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = cs.onSurface)
                if (me.role == "Hospital") Text("Contact person: ${me.name}", color = cs.onSurfaceVariant, fontSize = 14.sp)
                Text(me.email, color = cs.onSurfaceVariant, fontSize = 14.sp)
                Text("${me.phone}, ${me.city}", color = cs.onSurfaceVariant, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(me.role, cs.primary)
                    Pill(if (me.verified) "Verified" else "Pending", if (me.verified) Green else Amber)
                }
                if (me.role != "Admin") {
                    Spacer(Modifier.height(12.dp))
                    TextButton(onClick = { editing = true }) { Text("Edit profile") }
                }
            }
        }
        if (me.role == "Donor") {
            item { DonorHero(repo, me) }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Stat("Donations", history.size.toString(), Modifier.weight(1f))
                    Stat("Lives helped", (history.size * 3).toString(), Modifier.weight(1f))
                    Stat("Last donated", if (me.lastDonation == 0L) "Never" else fmt(me.lastDonation), Modifier.weight(1f))
                }
            }
            item { SectionTitle("Badges") }
            item {
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    badges.forEach { (label, need) ->
                        val got = history.size >= need
                        Text(
                            label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                            color = if (got) Color.White else cs.onSurfaceVariant,
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                                .background(if (got) cs.primary else cs.surfaceVariant).padding(vertical = 10.dp)
                        )
                    }
                }
            }
            item { SectionTitle("Donation history") }
            if (history.isEmpty()) item { Empty("Your donations appear here after a hospital marks a request fulfilled.") }
            items(history) { d -> ListRow(Icons.Filled.Favorite, d.hospitalName, fmt(d.date)) }
        }
        item { SectionTitle("Appearance") }
        item {
            Box(Modifier.padding(horizontal = 16.dp)) {
                ChoiceRow(listOf("System", "Light", "Dark"), repo.theme, perRow = 3) { repo.updateTheme(it) }
            }
        }
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
                    .clip(RoundedCornerShape(16.dp)).background(cs.surface).padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Sound effects", fontWeight = FontWeight.Medium, color = cs.onSurface)
                    Text("Soft chimes and taps", fontSize = 12.sp, color = cs.onSurfaceVariant)
                }
                Switch(checked = repo.sound, onCheckedChange = { repo.updateSound(it); if (it) Sfx.success() })
            }
        }
        item {
            OutlinedButton(
                onClick = { repo.signOut() },
                modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.ExitToApp, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Sign out")
            }
        }
    }
}

@Composable
fun EditProfileDialog(me: User, onDismiss: () -> Unit, onSave: (String, String, String, String, String) -> Unit) {
    var name by remember { mutableStateOf(me.name) }
    var phone by remember { mutableStateOf(me.phone) }
    var city by remember { mutableStateOf(me.city) }
    var org by remember { mutableStateOf(me.org) }
    var bg by remember { mutableStateOf(me.bloodGroup) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = cs.surface,
        title = { Text("Edit profile") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Field("Full name", name, { name = it })
                if (me.role == "Hospital") Field("Hospital name", org, { org = it })
                Field("Phone", phone, { phone = it }, KeyboardType.Phone)
                Field("City", city, { city = it })
                if (me.role == "Donor") {
                    Label("Blood group")
                    ChoiceRow(BLOOD_GROUPS, bg) { bg = it }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(name, phone, city, org, bg) }) { Text("Save") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

// ================================================================ shared components

@Composable
fun Alerts(repo: Repo, me: User) {
    val list = repo.notices.filter { it.userId == me.id }.sortedByDescending { it.time }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
        if (list.isEmpty()) item { Empty("No alerts yet.") }
        items(list) { n -> ListRow(Icons.Filled.Notifications, n.msg, fmtTime(n.time)) }
    }
}

@Composable
fun Avatar(user: User?, size: Dp) {
    val photo = user?.photo.orEmpty()
    val bmp = remember(photo) {
        if (photo.isBlank()) null else try {
            val bytes = Base64.decode(photo, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (e: Exception) { null }
    }
    if (bmp != null) {
        Image(bmp, null, Modifier.size(size).clip(CircleShape), contentScale = ContentScale.Crop)
    } else {
        Box(
            Modifier.size(size).clip(CircleShape).background(Brush.linearGradient(listOf(Deep, Crimson))),
            contentAlignment = Alignment.Center
        ) {
            Text(initials(user?.displayName ?: ""), color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.36f).sp)
        }
    }
}

@Composable
fun RequestCard(r: BloodReq, extra: String? = null, person: User? = null, actions: @Composable RowScope.() -> Unit = {}) {
    val critical = r.urgency == "Critical" && r.status == "Open"
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(22.dp)).background(cs.surface)
            .border(1.dp, if (critical) cs.primary.copy(alpha = 0.5f) else cs.outlineVariant, RoundedCornerShape(22.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
                Text(r.bloodGroup, color = cs.primary, fontWeight = FontWeight.Black, fontSize = 19.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.hospitalName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = cs.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${r.units} unit(s) in ${r.city}", color = cs.onSurfaceVariant, fontSize = 13.sp)
            }
            Pill(r.urgency, urgencyColor(r.urgency))
        }
        if (r.note.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(r.note, fontSize = 14.sp, color = cs.onSurface)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(r.status, statusColor(r.status))
            Spacer(Modifier.width(8.dp))
            Text("#${r.shortId}, ${fmtTime(r.created)}", fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
        if (extra != null) {
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (person != null) { Avatar(person, 26.dp); Spacer(Modifier.width(8.dp)) }
                Text(extra, fontSize = 13.sp, color = cs.onSurface, fontWeight = FontWeight.Medium)
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
            verticalAlignment = Alignment.CenterVertically, content = actions
        )
    }
}

fun urgencyColor(u: String) = when (u) { "Critical" -> Color(0xFFE5484D); "Urgent" -> Amber; else -> Color(0xFF5FA375) }
fun statusColor(s: String) = when (s) {
    "Open" -> Color(0xFF4A86D9); "Accepted" -> Color(0xFF9A6FD0); "Fulfilled" -> Green; else -> Color(0xFF8A8D95)
}

@Composable
fun Pill(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(cs.surface).padding(16.dp)) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = cs.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 13.sp, color = cs.onSurfaceVariant)
    }
}

@Composable
fun ListRow(icon: ImageVector, title: String, sub: String) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(20.dp)).background(cs.surface).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(cs.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = cs.primary, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp, color = cs.onSurface)
            Text(sub, fontSize = 12.sp, color = cs.onSurfaceVariant)
        }
    }
}

@Composable
fun Field(
    label: String, value: String, onChange: (String) -> Unit,
    keyboard: KeyboardType = KeyboardType.Text, password: Boolean = false, singleLine: Boolean = true
) {
    OutlinedTextField(
        value = value, onValueChange = onChange, label = { Text(label) }, singleLine = singleLine,
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp), shape = RoundedCornerShape(14.dp),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = cs.primary, focusedLabelColor = cs.primary, cursorColor = cs.primary,
            unfocusedBorderColor = cs.outlineVariant, focusedContainerColor = cs.surface, unfocusedContainerColor = cs.surface
        )
    )
}

@Composable
fun ChoiceRow(options: List<String>, selected: String, perRow: Int = 4, onSelect: (String) -> Unit) {
    Column(Modifier.padding(vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { o ->
                    val sel = o == selected
                    Box(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (sel) cs.primary else cs.surface)
                            .border(1.dp, if (sel) cs.primary else cs.outlineVariant, RoundedCornerShape(12.dp))
                            .clickable { onSelect(o) }.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(o, color = if (sel) Color.White else cs.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    }
                }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
fun Seg(text: String, sel: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(11.dp)).background(if (sel) cs.surface else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, color = if (sel) cs.primary else cs.onSurfaceVariant)
    }
}

@Composable
fun MainButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
fun Label(text: String) = Text(text, Modifier.padding(top = 12.dp), fontSize = 14.sp, color = cs.onSurfaceVariant, fontWeight = FontWeight.Medium)

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = cs.onBackground)

@Composable
fun Empty(text: String) =
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CuteDrop(54.dp)
        Spacer(Modifier.height(6.dp))
        Text(text, color = cs.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 14.sp)
    }

@Composable
fun Banner(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(16.dp)).background(Amber.copy(alpha = 0.15f)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Info, null, tint = Amber)
        Spacer(Modifier.width(10.dp))
        Text(text, color = cs.onSurface, fontSize = 14.sp)
    }
}
