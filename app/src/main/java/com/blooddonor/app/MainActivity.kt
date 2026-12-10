@file:OptIn(ExperimentalMaterial3Api::class)

package com.blooddonor.app

import android.content.Context
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

// ---------------------------------------------------------------- theme

val Crimson = Color(0xFF9D0B1A)
val Deep = Color(0xFF5C0610)
val Bg = Color(0xFFF6F6F8)
val Ink = Color(0xFF1B1C20)
val Muted = Color(0xFF6B6E76)
val Line = Color(0xFFE3E4E8)
val Soft = Color(0xFFFCE8EA)

private val AppColors = lightColorScheme(
    primary = Crimson, onPrimary = Color.White, secondary = Deep,
    background = Bg, surface = Color.White, onBackground = Ink, onSurface = Ink,
    primaryContainer = Soft, onPrimaryContainer = Deep, surfaceVariant = Color(0xFFEFEFF2)
)

// ---------------------------------------------------------------- data

val BLOOD_GROUPS = listOf("A+", "A-", "B+", "B-", "AB+", "AB-", "O+", "O-")
val URGENCY = listOf("Critical", "Urgent", "Normal")
const val DAY = 86_400_000L
const val GAP_DAYS = 90

data class User(
    val id: Long, val name: String, val email: String, val passHash: String, val salt: String,
    val role: String, val city: String, val phone: String, val bloodGroup: String = "",
    val lastDonation: Long = 0L, val available: Boolean = true, val verified: Boolean = false,
    val org: String = ""
)

data class BloodReq(
    val id: Long, val hospitalId: Long, val hospitalName: String, val bloodGroup: String,
    val units: Int, val urgency: String, val city: String, val contact: String, val note: String,
    val status: String, val donorId: Long = 0L, val created: Long, val closed: Long = 0L
)

data class Donation(val id: Long, val donorId: Long, val requestId: Long, val date: Long, val units: Int, val hospitalName: String)
data class Notice(val id: Long, val userId: Long, val msg: String, val time: Long)

fun now() = System.currentTimeMillis()
fun hash(p: String, salt: String): String =
    MessageDigest.getInstance("SHA-256").digest((salt + p).toByteArray()).joinToString("") { "%02x".format(it) }
fun fmt(t: Long): String = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(t))
fun fmtTime(t: Long): String = SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()).format(Date(t))
fun urgencyRank(u: String) = URGENCY.indexOf(u).let { if (it < 0) 9 else it }
val reqOrder = compareBy<BloodReq>({ urgencyRank(it.urgency) }, { -it.created })

private inline fun JSONArray.eachObj(f: (JSONObject) -> Unit) {
    for (i in 0 until length()) f(getJSONObject(i))
}

// ---------------------------------------------------------------- repository (local database)

class Repo(ctx: Context) {
    private val prefs = ctx.getSharedPreferences("bloodlink", Context.MODE_PRIVATE)
    val users = mutableStateListOf<User>()
    val requests = mutableStateListOf<BloodReq>()
    val donations = mutableStateListOf<Donation>()
    val notices = mutableStateListOf<Notice>()
    private var nextId = 1L

    var sessionId: Long
        get() = prefs.getLong("session", 0L)
        set(v) { prefs.edit().putLong("session", v).apply() }

    init {
        load()
        if (users.none { it.role == "Admin" }) {
            val s = UUID.randomUUID().toString()
            users.add(User(newId(), "Administrator", "admin@blood.app", hash("admin123", s), s, "Admin", "Pune", "", verified = true))
            save()
        }
    }

    private fun newId() = nextId++

    // ---- rules
    fun isEligible(u: User) = u.available && (u.lastDonation == 0L || now() - u.lastDonation >= GAP_DAYS * DAY)
    fun nextEligible(u: User) = u.lastDonation + GAP_DAYS * DAY
    fun matchingDonors(r: BloodReq) = users.filter {
        it.role == "Donor" && it.verified && it.bloodGroup == r.bloodGroup &&
            it.city.trim().equals(r.city.trim(), ignoreCase = true) && isEligible(it)
    }

    // ---- accounts
    fun register(name: String, email: String, pass: String, role: String, city: String, phone: String, bg: String, org: String): String? {
        val mail = email.trim().lowercase()
        if (name.isBlank() || city.isBlank() || phone.isBlank()) return "Fill in name, city and phone."
        if (!mail.contains("@") || !mail.contains(".")) return "Enter a valid email address."
        if (pass.length < 6) return "Password must be at least 6 characters."
        if (role == "Hospital" && org.isBlank()) return "Enter the hospital name."
        if (users.any { it.email == mail }) return "An account with this email already exists."
        val s = UUID.randomUUID().toString()
        val u = User(newId(), name.trim(), mail, hash(pass, s), s, role, city.trim(), phone.trim(),
            bloodGroup = if (role == "Donor") bg else "", org = org.trim())
        users.add(u)
        notify(u.id, "Welcome to BloodLink. An admin will verify your account shortly.")
        users.filter { it.role == "Admin" }.forEach { notify(it.id, "New ${role.lowercase()} waiting for verification: ${u.name}") }
        save()
        return null
    }

    fun login(email: String, pass: String): User? =
        users.firstOrNull { it.email == email.trim().lowercase() }?.takeIf { hash(pass, it.salt) == it.passHash }

    fun setVerified(id: Long, v: Boolean) {
        updateUser(id) { it.copy(verified = v) }
        notify(id, if (v) "Your account has been verified. You can now use all features." else "Your verification was removed by the admin.")
        save()
    }

    fun setAvailable(id: Long, v: Boolean) { updateUser(id) { it.copy(available = v) }; save() }

    // ---- requests
    fun postRequest(h: User, bg: String, units: Int, urgency: String, contact: String, note: String): Int {
        val r = BloodReq(newId(), h.id, h.org.ifBlank { h.name }, bg, units, urgency, h.city, contact.trim(), note.trim(), "Open", created = now())
        requests.add(r)
        val matches = matchingDonors(r)
        matches.forEach { notify(it.id, "$urgency: $bg needed at ${r.hospitalName}, ${r.city} ($units unit(s)). Open the app to accept.") }
        notify(h.id, "Request #${r.id} posted. ${matches.size} eligible donor(s) alerted.")
        save()
        return matches.size
    }

    fun accept(donorId: Long, reqId: Long): String? {
        val d = users.firstOrNull { it.id == donorId } ?: return "Account not found."
        val r = requests.firstOrNull { it.id == reqId } ?: return "Request not found."
        if (r.status != "Open") return "This request is no longer open."
        if (!d.verified) return "Your account is not verified yet."
        if (!isEligible(d)) return "You can donate again after the 90-day gap."
        updateReq(reqId) { it.copy(status = "Accepted", donorId = donorId) }
        notify(r.hospitalId, "${d.name} (${d.phone}) accepted your ${r.bloodGroup} request #${r.id}.")
        notify(donorId, "You accepted request #${r.id} at ${r.hospitalName}. Contact: ${r.contact}")
        save()
        return null
    }

    fun fulfil(reqId: Long) {
        val r = requests.firstOrNull { it.id == reqId } ?: return
        if (r.status != "Accepted") return
        val t = now()
        updateReq(reqId) { it.copy(status = "Fulfilled", closed = t) }
        donations.add(Donation(newId(), r.donorId, r.id, t, 1, r.hospitalName))
        updateUser(r.donorId) { it.copy(lastDonation = t) }
        notify(r.donorId, "Thank you for donating at ${r.hospitalName}. You can donate again from ${fmt(t + GAP_DAYS * DAY)}.")
        notify(r.hospitalId, "Request #${r.id} marked fulfilled.")
        save()
    }

    fun cancel(reqId: Long) {
        val r = requests.firstOrNull { it.id == reqId } ?: return
        if (r.status != "Open" && r.status != "Accepted") return
        updateReq(reqId) { it.copy(status = "Cancelled", closed = now()) }
        if (r.donorId != 0L) notify(r.donorId, "Request #${r.id} at ${r.hospitalName} was cancelled. No need to go.")
        notify(r.hospitalId, "Request #${r.id} cancelled.")
        save()
    }

    // ---- helpers
    private fun notify(userId: Long, msg: String) { notices.add(Notice(newId(), userId, msg, now())) }
    private fun updateUser(id: Long, f: (User) -> User) { val i = users.indexOfFirst { it.id == id }; if (i >= 0) users[i] = f(users[i]) }
    private fun updateReq(id: Long, f: (BloodReq) -> BloodReq) { val i = requests.indexOfFirst { it.id == id }; if (i >= 0) requests[i] = f(requests[i]) }

    // ---- persistence (JSON in SharedPreferences)
    private fun save() {
        val o = JSONObject()
        o.put("nextId", nextId)
        o.put("users", JSONArray().apply {
            users.forEach { u ->
                put(JSONObject().put("id", u.id).put("name", u.name).put("email", u.email).put("hash", u.passHash)
                    .put("salt", u.salt).put("role", u.role).put("city", u.city).put("phone", u.phone)
                    .put("bg", u.bloodGroup).put("last", u.lastDonation).put("avail", u.available)
                    .put("verified", u.verified).put("org", u.org))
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
                put(JSONObject().put("id", d.id).put("donor", d.donorId).put("req", d.requestId).put("date", d.date)
                    .put("units", d.units).put("hname", d.hospitalName))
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
        nextId = o.optLong("nextId", 1L)
        o.optJSONArray("users")?.eachObj {
            users.add(User(it.optLong("id"), it.optString("name"), it.optString("email"), it.optString("hash"),
                it.optString("salt"), it.optString("role"), it.optString("city"), it.optString("phone"),
                it.optString("bg"), it.optLong("last"), it.optBoolean("avail", true), it.optBoolean("verified"),
                it.optString("org")))
        }
        o.optJSONArray("requests")?.eachObj {
            requests.add(BloodReq(it.optLong("id"), it.optLong("hid"), it.optString("hname"), it.optString("bg"),
                it.optInt("units", 1), it.optString("urg"), it.optString("city"), it.optString("contact"),
                it.optString("note"), it.optString("status"), it.optLong("donor"), it.optLong("created"), it.optLong("closed")))
        }
        o.optJSONArray("donations")?.eachObj {
            donations.add(Donation(it.optLong("id"), it.optLong("donor"), it.optLong("req"), it.optLong("date"),
                it.optInt("units", 1), it.optString("hname")))
        }
        o.optJSONArray("notices")?.eachObj {
            notices.add(Notice(it.optLong("id"), it.optLong("uid"), it.optString("msg"), it.optLong("time")))
        }
    }
}

// ---------------------------------------------------------------- activity

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF5C0610.toInt()
        val repo = Repo(applicationContext)
        setContent {
            MaterialTheme(colorScheme = AppColors) {
                Surface(Modifier.fillMaxSize(), color = Bg) { App(repo) }
            }
        }
    }
}

fun toast(ctx: Context, msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_SHORT).show()

@Composable
fun App(repo: Repo) {
    var uid by remember { mutableLongStateOf(repo.sessionId) }
    val me = repo.users.firstOrNull { it.id == uid }
    if (me == null) {
        AuthScreen(repo) { uid = it.id; repo.sessionId = it.id }
    } else {
        HomeScreen(repo, me) { uid = 0L; repo.sessionId = 0L }
    }
}

// ---------------------------------------------------------------- auth

@Composable
fun AuthScreen(repo: Repo, onLogin: (User) -> Unit) {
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

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Box(
            Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Deep, Crimson)))
                .padding(start = 28.dp, top = 56.dp, end = 28.dp, bottom = 40.dp)
        ) {
            Column {
                Text("BloodLink", color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
                Spacer(Modifier.height(6.dp))
                Text("Find a verified donor in minutes, not hours.", color = Color.White.copy(alpha = 0.85f), fontSize = 16.sp)
            }
        }
        Column(Modifier.padding(24.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFFEDEDF0)).padding(4.dp)
            ) {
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
                if (register) {
                    val err = repo.register(name, email, pass, role, city, phone, bg, org)
                    if (err != null) toast(ctx, err) else repo.login(email, pass)?.let(onLogin)
                } else {
                    val u = repo.login(email, pass)
                    if (u == null) toast(ctx, "Email or password is incorrect.") else onLogin(u)
                }
            }
            if (!register) {
                Spacer(Modifier.height(18.dp))
                Text(
                    "Admin demo login: admin@blood.app / admin123",
                    Modifier.fillMaxWidth(), color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ---------------------------------------------------------------- home + navigation

@Composable
fun HomeScreen(repo: Repo, me: User, onLogout: () -> Unit) {
    val tabs: List<Pair<String, ImageVector>> = when (me.role) {
        "Admin" -> listOf("Overview" to Icons.Filled.Home, "Verify" to Icons.Filled.CheckCircle, "Requests" to Icons.Filled.Favorite)
        "Hospital" -> listOf("Requests" to Icons.Filled.Favorite, "New" to Icons.Filled.Add, "Alerts" to Icons.Filled.Notifications)
        else -> listOf("Requests" to Icons.Filled.Favorite, "Profile" to Icons.Filled.Person, "Alerts" to Icons.Filled.Notifications)
    }
    var tab by remember(me.id) { mutableIntStateOf(0) }

    Scaffold(
        containerColor = Bg,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(tabs[tab].first, fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text("${me.name}, ${me.role.lowercase()}", fontSize = 13.sp, color = Muted)
                    }
                },
                actions = { IconButton(onClick = onLogout) { Icon(Icons.Filled.ExitToApp, "Sign out", tint = Muted) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Bg)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                tabs.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i, onClick = { tab = i },
                        icon = { Icon(icon, label) }, label = { Text(label) },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = Soft, selectedIconColor = Crimson, selectedTextColor = Crimson
                        )
                    )
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            when (me.role) {
                "Admin" -> when (tab) { 0 -> AdminOverview(repo); 1 -> VerifyScreen(repo); else -> AllRequests(repo) }
                "Hospital" -> when (tab) { 0 -> HospitalRequests(repo, me); 1 -> NewRequest(repo, me) { tab = 0 }; else -> Alerts(repo, me) }
                else -> when (tab) { 0 -> DonorRequests(repo, me); 1 -> DonorProfile(repo, me); else -> Alerts(repo, me) }
            }
        }
    }
}

// ---------------------------------------------------------------- donor

@Composable
fun DonorRequests(repo: Repo, me: User) {
    val ctx = LocalContext.current
    val mine = repo.requests.filter { it.donorId == me.id && it.status == "Accepted" }
    val open = repo.requests
        .filter { it.status == "Open" && it.bloodGroup == me.bloodGroup && it.city.trim().equals(me.city.trim(), true) }
        .sortedWith(reqOrder)
    val canAccept = me.verified && repo.isEligible(me)

    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
        item { DonorHero(repo, me) }
        if (!me.verified) item { Banner("Your account is waiting for admin verification. You can accept requests once verified.") }
        if (mine.isNotEmpty()) {
            item { SectionTitle("You accepted") }
            items(mine) { r -> RequestCard(r, "Hospital contact: ${r.contact}") }
        }
        item { SectionTitle("${me.bloodGroup} requests in ${me.city}") }
        if (open.isEmpty()) item { Empty("No open requests match you right now. You'll get an alert when one does.") }
        items(open) { r ->
            RequestCard(r) {
                Button(
                    onClick = { toast(ctx, repo.accept(me.id, r.id) ?: "Accepted. The hospital has your number.") },
                    enabled = canAccept, shape = RoundedCornerShape(12.dp)
                ) { Text("Accept request") }
            }
        }
    }
}

@Composable
fun DonorHero(repo: Repo, me: User) {
    val eligible = repo.isEligible(me)
    val status = when {
        !me.available -> "You're marked unavailable"
        eligible -> "Eligible to donate"
        else -> "Eligible again on ${fmt(repo.nextEligible(me))}"
    }
    Box(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
            .background(Brush.linearGradient(listOf(Deep, Crimson))).padding(22.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(me.bloodGroup, color = Color.White, fontSize = 56.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp)
                Text(status, color = Color.White.copy(alpha = 0.9f), fontSize = 15.sp)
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
    }
}

@Composable
fun DonorProfile(repo: Repo, me: User) {
    val history = repo.donations.filter { it.donorId == me.id }.sortedByDescending { it.date }
    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
        item { ProfileCard(me) }
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Donations", history.size.toString(), Modifier.weight(1f))
                Stat("Last donated", if (me.lastDonation == 0L) "Never" else fmt(me.lastDonation), Modifier.weight(1f))
            }
        }
        item { SectionTitle("Donation history") }
        if (history.isEmpty()) item { Empty("Your donations will appear here after a hospital marks a request fulfilled.") }
        items(history) { d -> ListRow(Icons.Filled.Favorite, d.hospitalName, "${fmt(d.date)}, ${d.units} unit") }
    }
}

// ---------------------------------------------------------------- hospital

@Composable
fun HospitalRequests(repo: Repo, me: User) {
    val ctx = LocalContext.current
    val list = repo.requests.filter { it.hospitalId == me.id }.sortedWith(
        compareBy<BloodReq>({ if (it.status == "Open" || it.status == "Accepted") 0 else 1 }, { urgencyRank(it.urgency) }, { -it.created })
    )
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
        if (!me.verified) item { Banner("Your hospital is waiting for admin verification. You can post requests once verified.") }
        if (list.isEmpty()) item { Empty("No requests yet. Use New to post your first blood request.") }
        items(list) { r ->
            val donor = repo.users.firstOrNull { it.id == r.donorId }
            val extra = when {
                r.status == "Open" -> "${repo.matchingDonors(r).size} eligible donor(s) match"
                r.status == "Accepted" && donor != null -> "Donor: ${donor.name}, ${donor.phone}"
                r.status == "Fulfilled" && donor != null -> "Donated by ${donor.name}"
                else -> null
            }
            RequestCard(r, extra) {
                if (r.status == "Open" || r.status == "Accepted") {
                    OutlinedButton(onClick = { repo.cancel(r.id) }, shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
                }
                if (r.status == "Accepted") {
                    Button(onClick = { repo.fulfil(r.id); toast(ctx, "Marked fulfilled.") }, shape = RoundedCornerShape(12.dp)) {
                        Text("Mark fulfilled")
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
        Text("Posting for ${me.org.ifBlank { me.name }}, ${me.city}", color = Muted, fontSize = 14.sp)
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
                    toast(ctx, "Request posted. $alerted donor(s) alerted.")
                    onDone()
                }
            }
        }
    }
}

// ---------------------------------------------------------------- admin

@Composable
fun AdminOverview(repo: Repo) {
    val donors = repo.users.filter { it.role == "Donor" }
    val hospitals = repo.users.count { it.role == "Hospital" }
    val pending = repo.users.count { it.role != "Admin" && !it.verified }
    val active = repo.requests.count { it.status == "Open" || it.status == "Accepted" }
    val fulfilled = repo.requests.filter { it.status == "Fulfilled" }
    val avg = if (fulfilled.isEmpty()) "None yet"
    else String.format(Locale.US, "%.1f hrs", fulfilled.map { (it.closed - it.created) / 3_600_000.0 }.average())
    val maxCount = BLOOD_GROUPS.maxOf { g -> donors.count { it.bloodGroup == g } }.coerceAtLeast(1)

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat("Donors", donors.size.toString(), Modifier.weight(1f))
                Stat("Hospitals", hospitals.toString(), Modifier.weight(1f))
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
        item { Text("Donors by blood group", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.padding(top = 8.dp)) }
        item {
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp)) {
                BLOOD_GROUPS.forEach { g ->
                    val c = donors.count { it.bloodGroup == g }
                    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(g, Modifier.width(44.dp), fontWeight = FontWeight.SemiBold)
                        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(Color(0xFFEFEFF2))) {
                            Box(Modifier.fillMaxHeight().fillMaxWidth(c.toFloat() / maxCount).clip(RoundedCornerShape(5.dp)).background(Crimson))
                        }
                        Text("$c", Modifier.width(36.dp), textAlign = TextAlign.End, color = Muted)
                    }
                }
            }
        }
    }
}

@Composable
fun VerifyScreen(repo: Repo) {
    val pending = repo.users.filter { it.role != "Admin" && !it.verified }
    val verified = repo.users.filter { it.role != "Admin" && it.verified }
    LazyColumn(contentPadding = PaddingValues(bottom = 20.dp)) {
        item { SectionTitle("Waiting for verification") }
        if (pending.isEmpty()) item { Empty("Everyone is verified.") }
        items(pending) { u ->
            ListRow(if (u.role == "Donor") Icons.Filled.Person else Icons.Filled.Home, u.org.ifBlank { u.name }, userLine(u)) {
                Button(onClick = { repo.setVerified(u.id, true) }, shape = RoundedCornerShape(12.dp)) { Text("Verify") }
            }
        }
        item { SectionTitle("Verified") }
        if (verified.isEmpty()) item { Empty("No verified users yet.") }
        items(verified) { u ->
            ListRow(if (u.role == "Donor") Icons.Filled.Person else Icons.Filled.Home, u.org.ifBlank { u.name }, userLine(u)) {
                TextButton(onClick = { repo.setVerified(u.id, false) }) { Text("Revoke", color = Muted) }
            }
        }
    }
}

fun userLine(u: User) = if (u.role == "Donor") "Donor ${u.bloodGroup}, ${u.city}, ${u.phone}" else "Hospital, ${u.city}, ${u.phone}"

@Composable
fun AllRequests(repo: Repo) {
    val list = repo.requests.sortedWith(
        compareBy<BloodReq>({ if (it.status == "Open" || it.status == "Accepted") 0 else 1 }, { urgencyRank(it.urgency) }, { -it.created })
    )
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
        if (list.isEmpty()) item { Empty("No blood requests have been posted yet.") }
        items(list) { r ->
            RequestCard(r) {
                if (r.status == "Open" || r.status == "Accepted") {
                    OutlinedButton(onClick = { repo.cancel(r.id) }, shape = RoundedCornerShape(12.dp)) { Text("Cancel") }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- shared

@Composable
fun Alerts(repo: Repo, me: User) {
    val list = repo.notices.filter { it.userId == me.id }.sortedByDescending { it.time }
    LazyColumn(contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)) {
        if (list.isEmpty()) item { Empty("No alerts yet.") }
        items(list) { n -> ListRow(Icons.Filled.Notifications, n.msg, fmtTime(n.time)) }
    }
}

@Composable
fun RequestCard(r: BloodReq, extra: String? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(20.dp)).background(Color.White)
            .border(1.dp, if (r.urgency == "Critical" && r.status == "Open") Crimson.copy(alpha = 0.35f) else Line, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(Soft), contentAlignment = Alignment.Center) {
                Text(r.bloodGroup, color = Crimson, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(r.hospitalName, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Text("${r.units} unit(s) in ${r.city}", color = Muted, fontSize = 13.sp)
            }
            Pill(r.urgency, urgencyColor(r.urgency))
        }
        if (r.note.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(r.note, fontSize = 14.sp, color = Ink)
        }
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Pill(r.status, statusColor(r.status))
            Spacer(Modifier.width(8.dp))
            Text("Posted ${fmtTime(r.created)}", fontSize = 12.sp, color = Muted)
        }
        if (extra != null) {
            Spacer(Modifier.height(8.dp))
            Text(extra, fontSize = 13.sp, color = Deep, fontWeight = FontWeight.Medium)
        }
        Row(
            Modifier.fillMaxWidth().padding(top = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), content = actions
        )
    }
}

fun urgencyColor(u: String) = when (u) { "Critical" -> Color(0xFFC62828); "Urgent" -> Color(0xFFD9822B); else -> Color(0xFF4F7A5A) }
fun statusColor(s: String) = when (s) {
    "Open" -> Color(0xFF2B5FA8); "Accepted" -> Color(0xFF7A4FB0); "Fulfilled" -> Color(0xFF2E7D4F); else -> Muted
}

@Composable
fun Pill(text: String, color: Color) {
    Text(
        text, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.1f)).padding(horizontal = 10.dp, vertical = 4.dp)
    )
}

@Composable
fun ProfileCard(me: User) {
    Row(
        Modifier.padding(16.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(Crimson), contentAlignment = Alignment.Center) {
            Text(me.name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() },
                color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(me.name, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            Text(me.email, color = Muted, fontSize = 13.sp)
            Text("${me.phone}, ${me.city}", color = Muted, fontSize = 13.sp)
        }
        Pill(if (me.verified) "Verified" else "Pending", if (me.verified) Color(0xFF2E7D4F) else Color(0xFFD9822B))
    }
}

@Composable
fun Stat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(Color.White).padding(16.dp)) {
        Text(value, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Crimson, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(label, fontSize = 13.sp, color = Muted)
    }
}

@Composable
fun ListRow(icon: ImageVector, title: String, sub: String, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(18.dp)).background(Color.White).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(Soft), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Crimson, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium, fontSize = 15.sp)
            Text(sub, fontSize = 12.sp, color = Muted)
        }
        trailing()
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
            focusedBorderColor = Crimson, focusedLabelColor = Crimson, cursorColor = Crimson,
            unfocusedBorderColor = Line, focusedContainerColor = Color.White, unfocusedContainerColor = Color.White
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
                            .background(if (sel) Crimson else Color.White)
                            .border(1.dp, if (sel) Crimson else Line, RoundedCornerShape(12.dp))
                            .clickable { onSelect(o) }.padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(o, color = if (sel) Color.White else Ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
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
        modifier.clip(RoundedCornerShape(11.dp)).background(if (sel) Color.White else Color.Transparent)
            .clickable(onClick = onClick).padding(vertical = 11.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontWeight = if (sel) FontWeight.SemiBold else FontWeight.Normal, color = if (sel) Crimson else Muted)
    }
}

@Composable
fun MainButton(text: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth().height(54.dp), shape = RoundedCornerShape(14.dp)) {
        Text(text, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
fun Label(text: String) = Text(text, Modifier.padding(top = 12.dp), fontSize = 14.sp, color = Muted, fontWeight = FontWeight.Medium)

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(start = 20.dp, top = 16.dp, bottom = 6.dp), fontWeight = FontWeight.SemiBold, fontSize = 17.sp)

@Composable
fun Empty(text: String) =
    Text(text, Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 20.dp), color = Muted, textAlign = TextAlign.Center, fontSize = 14.sp)

@Composable
fun Banner(text: String) {
    Row(
        Modifier.fillMaxWidth().padding(16.dp).clip(RoundedCornerShape(16.dp)).background(Color(0xFFFFF3E0)).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Info, null, tint = Color(0xFFB26A00))
        Spacer(Modifier.width(10.dp))
        Text(text, color = Color(0xFF6E4300), fontSize = 14.sp)
    }
}
