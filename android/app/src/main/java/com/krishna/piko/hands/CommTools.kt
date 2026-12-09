package com.krishna.piko.hands

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject

private const val CONTACTS_REQUEST = 42

internal object ContactResolver {
    fun looksLikePhone(value: String): Boolean {
        val digits = value.filter { it.isDigit() }
        return digits.length >= 7 && value.any { it.isDigit() } &&
            value.all { it.isDigit() || it in "+()- ./" || it.isWhitespace() }
    }

    fun hasContactsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun requestContactsPermission(context: Context) {
        val activity = context as? Activity ?: return
        if (ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.READ_CONTACTS) ||
            !hasContactsPermission(context)
        ) {
            ActivityCompat.requestPermissions(
                activity,
                arrayOf(Manifest.permission.READ_CONTACTS),
                CONTACTS_REQUEST,
            )
        }
    }

    /**
     * Resolve a contact name or phone string to a dialable number.
     * Returns Pair(displayName, phone) or an error message string.
     */
    fun resolve(context: Context, who: String): Result {
        val query = who.trim()
        if (query.isEmpty()) return Result.Error("needs a name or phone number")
        if (looksLikePhone(query)) {
            val phone = PhoneNumbers.normalizeDialable(query)
            if (phone.isEmpty()) return Result.Error("needs a valid phone number")
            return Result.Ok(display = query, phone = phone)
        }
        if (!hasContactsPermission(context)) {
            requestContactsPermission(context)
            return Result.Error(
                "Contacts permission is needed to look up names. Allow it, or give a phone number.",
            )
        }
        val matches = lookupByName(context, query)
        if (matches.isEmpty()) return Result.Error("No contact matching $query")
        if (matches.size > 1) {
            val names = matches.take(4).joinToString(", ") { it.first }
            return Result.Error("Several contacts match $query ($names). Be more specific.")
        }
        val (name, phone) = matches.first()
        return Result.Ok(display = name, phone = phone)
    }

    private fun lookupByName(context: Context, query: String): List<Pair<String, String>> {
        val uri = ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        val selection = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("%$query%")
        val cursor = context.contentResolver.query(uri, projection, selection, args, null)
            ?: return emptyList()
        val needle = query.lowercase()
        val exact = mutableListOf<Pair<String, String>>()
        val partial = mutableListOf<Pair<String, String>>()
        cursor.use {
            while (it.moveToNext()) {
                val name = it.getString(0)?.trim().orEmpty()
                val number = it.getString(1)?.trim().orEmpty()
                if (name.isEmpty() || number.isEmpty()) continue
                val phone = PhoneNumbers.normalizeDialable(number)
                if (phone.isEmpty()) continue
                val pair = name to phone
                when {
                    name.equals(query, ignoreCase = true) -> exact.add(pair)
                    name.lowercase().contains(needle) -> partial.add(pair)
                }
            }
        }
        val pool = if (exact.isNotEmpty()) exact else partial
        // Dedupe by phone digits
        val seen = linkedSetOf<String>()
        return pool.filter { (_, phone) ->
            val key = phone.filter { it.isDigit() }
            seen.add(key)
        }
    }

    sealed class Result {
        data class Ok(val display: String, val phone: String) : Result()
        data class Error(val message: String) : Result()
    }
}

private fun toolWhoArg(args: JSONObject): String {
    val raw = args.optString("who").ifBlank { args.optString("name") }.ifBlank { args.optString("number") }.trim()
    val normalized = PhoneNumbers.normalizeDialable(raw)
    return if (normalized.count { it.isDigit() } >= 7) normalized else raw
}

class DialTool(private val context: Context) : Tool {
    override val name = "dial"

    override fun schema() = functionSchema(
        name,
        "Open the phone dialer for a contact name or phone number. Prefer this for call requests. User confirms before the call starts.",
        objectSchema(
            JSONObject()
                .put("who", stringProp("Contact name or phone number, for example Mom or +15551234567")),
            listOf("who"),
        ),
    )

    override fun run(args: JSONObject): String {
        return when (val resolved = ContactResolver.resolve(context, toolWhoArg(args))) {
            is ContactResolver.Result.Error -> resolved.message
            is ContactResolver.Result.Ok -> {
                val tel = PhoneNumbers.normalizeDialable(resolved.phone)
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$tel"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return try {
                    context.startActivity(intent)
                    "Opened dialer for ${resolved.display}"
                } catch (_: Exception) {
                    "Could not open the dialer"
                }
            }
        }
    }
}

class MessageTool(private val context: Context) : Tool {
    override val name = "message"

    override fun schema() = functionSchema(
        name,
        "Open the SMS composer for a contact name or phone number with an optional body. User hits send.",
        objectSchema(
            JSONObject()
                .put("who", stringProp("Contact name or phone number"))
                .put("body", stringProp("Optional message text")),
            listOf("who"),
        ),
    )

    override fun run(args: JSONObject): String {
        val body = args.optString("body").ifBlank { args.optString("text") }.trim()
        return when (val resolved = ContactResolver.resolve(context, toolWhoArg(args))) {
            is ContactResolver.Result.Error -> resolved.message
            is ContactResolver.Result.Ok -> {
                val uri = Uri.parse("smsto:${PhoneNumbers.normalizeDialable(resolved.phone)}")
                val intent = Intent(Intent.ACTION_SENDTO, uri)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (body.isNotEmpty()) {
                    intent.putExtra("sms_body", body)
                    intent.putExtra(Intent.EXTRA_TEXT, body)
                }
                return try {
                    context.startActivity(intent)
                    if (body.isEmpty()) {
                        "Opened messages for ${resolved.display}"
                    } else {
                        "Opened message to ${resolved.display}"
                    }
                } catch (_: Exception) {
                    "Could not open messages"
                }
            }
        }
    }
}
