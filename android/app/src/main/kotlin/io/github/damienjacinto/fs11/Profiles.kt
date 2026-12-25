package io.github.damienjacinto.fs11

import android.content.SharedPreferences
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The pictures of the profiles, drawn by scripts/profile-icons.js. Their names are saved. */
enum class ProfileIcon(@param:DrawableRes val picture: Int, @param:StringRes val label: Int) {
    FOX(R.drawable.profile_fox, R.string.icon_fox),
    PANDA(R.drawable.profile_panda, R.string.icon_panda),
    ROBOT(R.drawable.profile_robot, R.string.icon_robot),
    ASTRONAUT(R.drawable.profile_astronaut, R.string.icon_astronaut),
    CAT(R.drawable.profile_cat, R.string.icon_cat),
    NINJA(R.drawable.profile_ninja, R.string.icon_ninja),
    ALIEN(R.drawable.profile_alien, R.string.icon_alien),
    GHOST(R.drawable.profile_ghost, R.string.icon_ghost),
    MONSTER(R.drawable.profile_monster, R.string.icon_monster),
    UNICORN(R.drawable.profile_unicorn, R.string.icon_unicorn),
    DINOSAUR(R.drawable.profile_dinosaur, R.string.icon_dinosaur),
    SHARK(R.drawable.profile_shark, R.string.icon_shark),
    OWL(R.drawable.profile_owl, R.string.icon_owl),
    PENGUIN(R.drawable.profile_penguin, R.string.icon_penguin),
    LION(R.drawable.profile_lion, R.string.icon_lion),
    PIRATE(R.drawable.profile_pirate, R.string.icon_pirate),
    WIZARD(R.drawable.profile_wizard, R.string.icon_wizard),
    POPCORN(R.drawable.profile_popcorn, R.string.icon_popcorn),
    FROG(R.drawable.profile_frog, R.string.icon_frog),
    OCTOPUS(R.drawable.profile_octopus, R.string.icon_octopus),
}

/** Someone who uses the app. [name] is empty until chosen. */
data class Profile(val id: Int, val name: String, val icon: ProfileIcon) {
    companion object {
        /** The first profile has what was saved before there were profiles. */
        val FIRST = Profile(1, "", ProfileIcon.FOX)
        const val MAX_NAME = 20
    }
}

/** Who uses the app, and who does now. See [Fs11App] for what each one keeps. */
class Profiles(private val saved: SharedPreferences) {
    var all by mutableStateOf(readProfiles(saved.getString(PROFILES, null)))
        private set
    var current by mutableStateOf(saved.getInt(CURRENT, 0).let { id -> all.find { it.id == id } ?: all.first() })
        private set

    fun add(name: String, icon: ProfileIcon): Profile {
        // Never the number of a deleted one
        val id = maxOf(saved.getInt(LAST_ID, 0), all.maxOf { it.id }) + 1
        val profile = Profile(id, cleanName(name), icon)
        saved.edit { putInt(LAST_ID, id) }
        save(all + profile)
        return profile
    }

    fun select(profile: Profile) {
        Log.i(TAG, "Profile: ${profile.id}")
        current = profile
        saved.edit { putInt(CURRENT, profile.id) }
    }

    fun rename(name: String) = change(current.copy(name = cleanName(name)))

    fun choose(icon: ProfileIcon) = change(current.copy(icon = icon))

    private fun change(new: Profile) {
        current = new
        save(all.map { if (it.id == current.id) current else it })
    }

    fun remove(profile: Profile) = save(all.filter { it.id != profile.id })

    private fun save(new: List<Profile>) {
        all = new
        saved.edit { putString(PROFILES, writeProfiles(new)) }
    }

    private companion object {
        const val PROFILES = "profiles"
        const val CURRENT = "current"
        const val LAST_ID = "last_id"
    }
}

internal fun cleanName(name: String) = name.trim().take(Profile.MAX_NAME).trim()

/** The first icon that no profile has, or the least used. */
internal fun freeIcon(profiles: List<Profile>): ProfileIcon =
    ProfileIcon.entries.minBy { icon -> profiles.count { it.icon == icon } }

internal fun writeProfiles(profiles: List<Profile>): String = JSONArray(
    profiles.map { JSONObject().put("id", it.id).put("name", it.name).put("icon", it.icon.name) },
).toString()

/** At least one. */
internal fun readProfiles(text: String?): List<Profile> = try {
    val saved = JSONArray(text ?: "[]")
    (0 until saved.length()).map { saved.getJSONObject(it) }.map { json ->
        val icon = ProfileIcon.entries.find { it.name == json.optString("icon") }
        Profile(json.getInt("id"), json.optString("name"), icon ?: Profile.FIRST.icon)
    }
} catch (e: JSONException) {
    Log.e(TAG, "Profiles not read", e)
    emptyList()
}.ifEmpty { listOf(Profile.FIRST) }
