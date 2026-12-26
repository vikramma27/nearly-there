package app.nearlythere

import android.app.Activity
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import android.util.Log
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.Logger
import com.google.firebase.database.ValueEventListener
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

/** Something went wrong that the person should be told in plain words. */
class Trouble(val kind: Kind) : Exception(kind.name) { enum class Kind { OFFLINE, BUSY, NO_SUCH_CODE, EXPIRED, TAKEN, FAILED } }
/** The database rules said no. */
class Denied : Exception()

/** Server time, whatever the phone's own clock says and even when someone changes it on the way. */
class Clock {
    @Volatile private var base = System.currentTimeMillis() - SystemClock.elapsedRealtime()
    @Volatile var known = false; private set
    fun set(offset: Long) { known = true; base = System.currentTimeMillis() + offset - SystemClock.elapsedRealtime() }
    fun now() = SystemClock.elapsedRealtime() + base
}

/** The only file that knows Firebase. Another free service could take its place here. */
class Cloud(private val c: Context) {
    val clock = Clock()
    private val fb = FirebaseApp.initializeApp(c, FirebaseOptions.Builder().setApiKey(BuildConfig.FIREBASE_API_KEY).setProjectId("nearly-there-app")
        .setApplicationId("1:679331182335:android:f918bc77df05bdea167eca").setDatabaseUrl("https://nearly-there-app-default-rtdb.asia-southeast1.firebasedatabase.app").build())
    private val auth = FirebaseAuth.getInstance(fb).also { if (BuildConfig.TRIAL) it.useEmulator("10.0.2.2", 9099) }
    private val db = FirebaseDatabase.getInstance(fb).also { if (BuildConfig.TRIAL) { it.setLogLevel(Logger.Level.DEBUG); it.useEmulator("10.0.2.2", 9000) }; it.goOffline() }

    fun internet(): Boolean {
        val m = c.getSystemService(ConnectivityManager::class.java)
        return m.getNetworkCapabilities(m.activeNetwork ?: return false)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }

    private suspend fun <T> limit(millis: Long = 15_000, work: suspend () -> T): T = try { withTimeout(millis) { work() } }
        catch (e: TimeoutCancellationException) { throw Trouble(if (internet()) Trouble.Kind.BUSY else Trouble.Kind.OFFLINE) }
        catch (e: FirebaseNetworkException) { throw Trouble(Trouble.Kind.OFFLINE) }

    // --- who is this ---

    val uid get() = auth.currentUser?.uid
    val isGoogle get() = auth.currentUser?.isAnonymous == false

    /** Signs in as a guest when nobody is signed in, or when the old guest account is gone: Firebase deletes guests that were away for 30 days. */
    suspend fun person(): String = limit {
        auth.currentUser?.let { u -> try { u.getIdToken(false).await(); return@limit u.uid } catch (e: FirebaseException) { if (gone(e)) auth.signOut() else throw e } }
        auth.signInAnonymously().await().user!!.uid
    }

    /** Firebase has several answers for an account that no longer exists, and packs some of them into a general error. */
    private fun gone(e: FirebaseException) = e is FirebaseAuthInvalidUserException || listOf("INVALID_REFRESH_TOKEN", "USER_NOT_FOUND", "TOKEN_EXPIRED").any { it in e.message.orEmpty() }

    /** The Google name, or null when the person closed the window. A guest keeps their account and gets Google added to it. */
    suspend fun google(a: Activity): String? {
        val token = try {
            val ask = GetCredentialRequest.Builder().addCredentialOption(GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT).build()).build()
            GoogleIdTokenCredential.createFrom(CredentialManager.create(a).getCredential(a, ask).credential.data).idToken
        } catch (e: GetCredentialCancellationException) { return null } catch (e: GetCredentialException) { throw Trouble(if (internet()) Trouble.Kind.FAILED else Trouble.Kind.OFFLINE) }
        val proof = GoogleAuthProvider.getCredential(token, null)
        return limit {
            val guest = auth.currentUser?.takeIf { it.isAnonymous }
            val r = try { guest?.linkWithCredential(proof)?.await() } catch (e: FirebaseAuthUserCollisionException) { null } catch (e: FirebaseAuthInvalidUserException) { null }
            (r ?: auth.signInWithCredential(proof).await()).user?.let { u -> u.displayName ?: u.providerData.firstNotNullOfOrNull { it.displayName } }.orEmpty()
        }
    }

    suspend fun deleteAccount(a: Activity) {
        val u = auth.currentUser ?: return
        try { limit { u.delete().await() } }
        catch (e: FirebaseAuthRecentLoginRequiredException) { google(a) ?: throw Trouble(Trouble.Kind.FAILED); limit { auth.currentUser?.delete()?.await() } }
        catch (e: FirebaseException) { if (!gone(e)) throw e }
        auth.signOut()
    }

    // --- the database ---

    /** Only a phone with an open meetup holds one of the 100 free connections. */
    fun online() = db.goOnline()
    fun offline() = db.goOffline()
    /**
     * Firebase hangs up by itself after a minute without work, and neither [online] nor waiting for the line counts as work. Whoever needed longer
     * than that for the form never got a line again. So this asks for something real, a code that nobody can have, for as long as it waits.
     */
    suspend fun connect() {
        online()
        val work = db.getReference("codes/-")
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) {}
            override fun onCancelled(e: DatabaseError) {}
        }
        work.addValueEventListener(l)
        try {
            limit {
                // Firebase gives a stuck attempt half a minute. On a weak network a fresh one is often through in a second.
                if (withTimeoutOrNull(6_000) { watch(".info/connected").first { it == true } } == null) { Log.w("NearlyThere", "no line yet, once more"); offline(); online(); watch(".info/connected").first { it == true } }
            }
            (limit { watch(".info/serverTimeOffset").first { it is Number } } as Number).let { clock.set(it.toLong()) }
        } finally { work.removeEventListener(l) }
    }

    fun watch(path: String): Flow<Any?> = callbackFlow {
        val ref = db.getReference(path)
        val l = object : ValueEventListener {
            override fun onDataChange(s: DataSnapshot) { trySend(s.value) }
            override fun onCancelled(e: DatabaseError) { close(reason(e)) }
        }
        ref.addValueEventListener(l)
        awaitClose { ref.removeEventListener(l) }
    }.buffer(Channel.UNLIMITED)

    suspend fun get(path: String): Any? = limit { watch(path).first() }

    private fun reason(e: DatabaseError): Exception = if (e.code == DatabaseError.PERMISSION_DENIED) Denied() else Trouble(Trouble.Kind.FAILED)

    /** All or nothing. Waits until the server has said yes. */
    suspend fun put(vararg values: Pair<String, Any?>): Unit = try {
        limit { suspendCancellableCoroutine<Unit> { k -> db.reference.updateChildren(mapOf(*values)) { e, _ -> if (e == null) k.resume(Unit) else k.resumeWithException(reason(e)) } } }
    } catch (e: Trouble) { db.purgeOutstandingWrites(); throw e }

    /** Goes out now, or as soon as there is a connection again. */
    fun send(vararg values: Pair<String, Any?>, done: (Boolean) -> Unit = {}) { db.reference.updateChildren(mapOf(*values)) { e, _ -> done(e == null) } }

    /** Asks the server to remove this as soon as the phone is no longer connected, whatever the reason. */
    fun removeWhenGone(path: String) { db.getReference(path).onDisconnect().removeValue() }
}
