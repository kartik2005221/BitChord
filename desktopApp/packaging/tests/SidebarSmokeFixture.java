import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.prefs.Preferences;

class SidebarSmokeFixture {
    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }

    public static void main(String[] args) throws Exception {
        if (System.getProperty("java.util.prefs.userRoot") == null) {
            throw new IllegalArgumentException("Set -Djava.util.prefs.userRoot to a disposable directory");
        }
        var preferences = Preferences.userRoot().node("com.music.bitchord.desktop");
        var second = String.join("#", encode("other-smoke-local"), encode("Fixture Second Playlist"), "");
        preferences.put("playlists.0", preferences.get("playlists.0", "") + "\n" + second);
        var firstPin = String.join("|", encode("menu-smoke-local"), encode("Fixture Local Playlist"), "", "", "", "");
        var secondPin = String.join("|", encode("other-smoke-local"), encode("Fixture Second Playlist"), "", "", "", "");
        preferences.put("sidebar_playlist_pins.0", firstPin + "\n" + secondPin);
        preferences.flush();
    }
}
