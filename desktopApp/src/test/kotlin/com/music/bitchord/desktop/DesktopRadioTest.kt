package com.music.bitchord.desktop

import com.music.bitchord.data.model.BrowseType
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class DesktopRadioTest {
    @Test
    fun localizesCardsWhileGroupingByEnglishTitlesAndPlaylistIdentity() {
        val discover = card("PLdiscover", "Découvertes")
        val my = card("VLmy", "Ma sélection 3")
        val first = card("VLfirst", "Mix Détente 1")
        val second = card("VLsecond", "Mix Détente 2")
        val supermix = card("VLsuper", "Supermix Détente")
        val personal = card("VLpersonal", "Mon super mix")
        val shown = listOf(discover, my, second, supermix, personal, first, first, card("UCartist", "Artist"))
        val english = listOf(
            first.copy(title = "CHILL Mix 1"),
            personal.copy(title = "My Supermix"),
            supermix.copy(title = "Chill Supermix"),
            my.copy(title = "My Mix 3"),
            discover.copy(browseId = "VLPLdiscover", title = "Discover Mix"),
            second.copy(title = "Chill Mix 2"),
        )

        val sections = desktopRadioSections(shown, english)

        assertEquals(listOf("named", "yours", "mood:chill"), sections.map { it.key })
        assertEquals(listOf("Mon super mix", "Découvertes"), sections[0].items.map { it.title })
        assertEquals(listOf(my), sections[1].items)
        assertEquals("Mix Détente", sections[2].title)
        assertEquals(listOf(supermix, first, second), sections[2].items)
        assertEquals(BrowseType.PLAYLIST, discover.radioPlaylist()?.type)
        assertEquals("VLPLdiscover", discover.radioPlaylist()?.browseId)
        assertNull(card("UCartist", "Artist").radioPlaylist())
        assertNull(card(null, "Track").radioPlaylist())
    }

    @Test
    fun englishLoadsOnceAndEnglishLookupFailureUsesShownTitles() = runTest {
        val calls = mutableListOf<String>()
        val release = card("VLnew", "New Release Mix")
        val result = loadDesktopRadio("en-GB", { true }) {
            calls += it
            Result.success(listOf(release))
        }
        assertEquals(listOf("en-GB"), calls)
        assertEquals("named", assertIs<UiState.Success<List<DesktopRadioSection>>>(result).data.single().key)

        val local = loadDesktopRadio("fr", { true }) {
            if (it == "fr") Result.success(listOf(release.copy(title = "Nouveautés")))
            else Result.failure(IllegalStateException("English unavailable"))
        }
        val fallback = assertIs<UiState.Success<List<DesktopRadioSection>>>(local).data.single()
        assertEquals("yours", fallback.key)
        assertEquals("Nouveautés", fallback.items.single().title)
    }

    @Test
    fun signedOutAndSupersededRequestsCannotPublish() = runTest {
        var current = false
        assertNull(loadDesktopRadio("en", { current }) { error("Guest requests must not run") })

        current = true
        val started = CompletableDeferred<Unit>()
        val completed = CompletableDeferred<Result<List<ShelfItem>>>()
        val pending = async {
            loadDesktopRadio("en", { current }) {
                started.complete(Unit)
                completed.await()
            }
        }
        started.await()
        current = false
        completed.complete(Result.success(listOf(card("VLprivate", "Previous listener's mix"))))
        assertNull(pending.await())

        current = true
        assertIs<UiState.Error>(loadDesktopRadio("en", { current }) { Result.failure(IllegalStateException("Offline")) })
        assertEquals(
            emptyList(),
            assertIs<UiState.Success<List<DesktopRadioSection>>>(
                loadDesktopRadio("en", { current }) { Result.success(emptyList()) },
            ).data,
        )
    }

    private fun card(id: String?, title: String) =
        ShelfItem(title, "", null, videoId = null, browseId = id)
}
