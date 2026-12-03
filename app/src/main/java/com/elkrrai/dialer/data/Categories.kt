package com.elkrrai.dialer.data

import android.content.ContentValues
import android.content.Context
import android.provider.ContactsContract.CommonDataKinds.GroupMembership
import android.provider.ContactsContract.Data
import android.provider.ContactsContract.Groups
import android.provider.ContactsContract.RawContacts
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** [color] is an index into the UI's category palette. */
data class Category(val name: String, val color: Int, val builtIn: Boolean = false) {
    fun holds(groups: Set<String>): Boolean = name.lowercase() in groups
}

/**
 * The list of categories and their colours is the app's own. Who is in a category is stored in
 * the phone's contact groups of the same name, so it follows the contacts' accounts.
 */
object Categories {
    private const val PREFS = "categories"
    private const val KEY = "list"

    private val defaults = listOf(
        Category("Family", 0, builtIn = true),
        Category("Work", 1, builtIn = true),
        Category("Friends", 2, builtIn = true),
    )
    private val _list = MutableStateFlow(defaults)
    val list: StateFlow<List<Category>> = _list.asStateFlow()

    /** Reads the saved list. Safe to call from every activity. */
    fun init(context: Context) {
        val saved = prefs(context).getString(KEY, null) ?: return
        runCatching {
            val array = JSONArray(saved)
            val stored = List(array.length()) {
                val item = array.getJSONObject(it)
                Category(item.getString("name"), item.getInt("color"), item.optBoolean("builtIn"))
            }
            // A list saved by an earlier version lacks the built-in categories added since.
            _list.value = stored + defaults.filter { default ->
                stored.none { it.name.equals(default.name, ignoreCase = true) }
            }
        }
    }

    fun isNameFree(name: String, except: Category? = null): Boolean =
        !name.equals("All", ignoreCase = true) &&
            _list.value.none { it != except && it.name.equals(name, ignoreCase = true) }

    fun add(context: Context, name: String, color: Int) = save(context, _list.value + Category(name, color))

    suspend fun update(context: Context, old: Category, name: String, color: Int) {
        if (!old.builtIn && name != old.name) {
            renameGroups(context, old.name, name)
            QuietHours.categoryRenamed(context, old.name, name)
        }
        save(context, _list.value.map { if (it == old) old.copy(name = name, color = color) else it })
    }

    /** Removes the category from Dialer only. The phone's contact group is left as it is. */
    fun remove(context: Context, category: Category) = save(context, _list.value - category)

    /** Contact id to the lower-cased titles of its groups. */
    suspend fun memberships(context: Context): Map<Long, Set<String>> = withContext(Dispatchers.IO) {
        membershipsNow(context)
    }

    /** [memberships] without switching threads, for the quiet-hours check of a ringing call. */
    fun membershipsNow(context: Context): Map<Long, Set<String>> = runCatching {
        val titles = groups(context).associate { it.id to it.title.lowercase() }
        val result = HashMap<Long, MutableSet<String>>()
        context.contentResolver.query(
            Data.CONTENT_URI,
            arrayOf(Data.CONTACT_ID, GroupMembership.GROUP_ROW_ID),
            "${Data.MIMETYPE} = ?", arrayOf(GroupMembership.CONTENT_ITEM_TYPE), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                val title = titles[cursor.getLong(1)] ?: continue
                result.getOrPut(cursor.getLong(0)) { HashSet() }.add(title)
            }
        }
        result as Map<Long, Set<String>>
    }.getOrDefault(emptyMap())

    /** Returns how many contacts couldn't be added, for example ones stored on the SIM. */
    suspend fun assign(context: Context, contactIds: Collection<Long>, category: Category): Int =
        withContext(Dispatchers.IO) {
            val members = memberships(context)
            val groups = runCatching { groups(context).toMutableList() }.getOrDefault(mutableListOf())
            contactIds.count { contactId ->
                if (category.holds(members[contactId].orEmpty())) return@count false
                val added = runCatching {
                    val raw = rawContacts(context, contactId)
                        .filter { it.editable }
                        .minByOrNull { if (it.account.type == "com.google") 0 else 1 }
                        ?: return@runCatching false
                    // Groups belong to one account, so each account needs its own copy.
                    val group = groups.firstOrNull {
                        it.account == raw.account && it.title.equals(category.name, ignoreCase = true)
                    } ?: createGroup(context, category.name, raw.account).also { groups += it }
                    val values = ContentValues().apply {
                        put(Data.RAW_CONTACT_ID, raw.id)
                        put(Data.MIMETYPE, GroupMembership.CONTENT_ITEM_TYPE)
                        put(GroupMembership.GROUP_ROW_ID, group.id)
                    }
                    context.contentResolver.insert(Data.CONTENT_URI, values) != null
                }.getOrDefault(false)
                !added
            }
        }

    suspend fun unassign(context: Context, contactIds: Collection<Long>, category: Category) {
        withContext(Dispatchers.IO) {
            runCatching {
                val groupIds = groups(context)
                    .filter { it.title.equals(category.name, ignoreCase = true) }
                    .map { it.id }
                if (groupIds.isEmpty()) return@runCatching
                contactIds.forEach { contactId ->
                    rawContacts(context, contactId).forEach { raw ->
                        context.contentResolver.delete(
                            Data.CONTENT_URI,
                            "${Data.RAW_CONTACT_ID} = ? AND ${Data.MIMETYPE} = ? AND " +
                                "${GroupMembership.GROUP_ROW_ID} IN (${groupIds.joinToString()})",
                            arrayOf(raw.id.toString(), GroupMembership.CONTENT_ITEM_TYPE),
                        )
                    }
                }
            }
        }
    }

    private data class Account(val name: String?, val type: String?, val dataSet: String?)

    private data class Group(val id: Long, val title: String, val account: Account, val readOnly: Boolean)

    private data class RawContact(val id: Long, val account: Account) {
        /** Messaging apps and SIM cards don't keep group memberships. */
        val editable: Boolean
            get() = listOf("whatsapp", "telegram", "viber", "securesms", ".sim", "usim")
                .none { account.type.orEmpty().lowercase().contains(it) }
    }

    private fun groups(context: Context): List<Group> {
        val result = mutableListOf<Group>()
        context.contentResolver.query(
            Groups.CONTENT_URI,
            arrayOf(
                Groups._ID, Groups.TITLE, Groups.ACCOUNT_NAME, Groups.ACCOUNT_TYPE,
                Groups.DATA_SET, Groups.GROUP_IS_READ_ONLY,
            ),
            "${Groups.DELETED} = 0", null, null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                result += Group(
                    id = cursor.getLong(0),
                    title = cursor.getString(1).orEmpty(),
                    account = Account(cursor.getString(2), cursor.getString(3), cursor.getString(4)),
                    readOnly = cursor.getInt(5) != 0,
                )
            }
        }
        return result
    }

    private fun rawContacts(context: Context, contactId: Long): List<RawContact> {
        val result = mutableListOf<RawContact>()
        context.contentResolver.query(
            RawContacts.CONTENT_URI,
            arrayOf(RawContacts._ID, RawContacts.ACCOUNT_NAME, RawContacts.ACCOUNT_TYPE, RawContacts.DATA_SET),
            "${RawContacts.CONTACT_ID} = ? AND ${RawContacts.DELETED} = 0", arrayOf(contactId.toString()), null,
        )?.use { cursor ->
            while (cursor.moveToNext()) {
                result += RawContact(
                    cursor.getLong(0),
                    Account(cursor.getString(1), cursor.getString(2), cursor.getString(3)),
                )
            }
        }
        return result
    }

    private fun createGroup(context: Context, title: String, account: Account): Group {
        val values = ContentValues().apply {
            put(Groups.TITLE, title)
            put(Groups.GROUP_VISIBLE, 1)
            // The provider rejects an account name without a type, and the other way round.
            if (account.name != null && account.type != null) {
                put(Groups.ACCOUNT_NAME, account.name)
                put(Groups.ACCOUNT_TYPE, account.type)
                account.dataSet?.let { put(Groups.DATA_SET, it) }
            }
        }
        val uri = checkNotNull(context.contentResolver.insert(Groups.CONTENT_URI, values))
        return Group(checkNotNull(uri.lastPathSegment).toLong(), title, account, readOnly = false)
    }

    private suspend fun renameGroups(context: Context, from: String, to: String) {
        withContext(Dispatchers.IO) {
            runCatching {
                groups(context)
                    .filter { !it.readOnly && it.title.equals(from, ignoreCase = true) }
                    .forEach { group ->
                        context.contentResolver.update(
                            Groups.CONTENT_URI,
                            ContentValues().apply { put(Groups.TITLE, to) },
                            "${Groups._ID} = ?", arrayOf(group.id.toString()),
                        )
                    }
            }
        }
    }

    private fun save(context: Context, categories: List<Category>) {
        _list.value = categories
        val array = JSONArray()
        categories.forEach {
            array.put(JSONObject().put("name", it.name).put("color", it.color).put("builtIn", it.builtIn))
        }
        prefs(context).edit().putString(KEY, array.toString()).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
