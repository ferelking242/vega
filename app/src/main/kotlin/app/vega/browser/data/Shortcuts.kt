package app.vega.browser.data

import app.vega.browser.R

/** One shipped site inside a folder. */
data class Shortcut(val title: String, val url: String)

/** A home folder: a named group of shipped sites, shown as one chip on the home screen. */
data class ShortcutFolder(val id: String, val title: String, val icon: Int, val sites: List<Shortcut>)

/**
 * The folders home ships with. They are read-only: bookmarks stay the user's own list, and a
 * folder is the fast way to a site the app knows rather than something to curate. Adding one
 * to bookmarks is one press away on its tile's menu.
 */
object Shortcuts {

    val folders: List<ShortcutFolder> = listOf(
        ShortcutFolder(
            id = "code", title = "Coding", icon = R.drawable.broken_code_1,
            sites = listOf(
                Shortcut("GitHub", "https://github.com"),
                Shortcut("OpenHands", "https://app.all-hands.dev"),
                Shortcut("GitLab", "https://gitlab.com"),
                Shortcut("Stack Overflow", "https://stackoverflow.com"),
                Shortcut("MDN", "https://developer.mozilla.org"),
                Shortcut("Hugging Face", "https://huggingface.co"),
                Shortcut("ChatGPT", "https://chatgpt.com"),
                Shortcut("Claude", "https://claude.ai"),
                Shortcut("Google AI Studio", "https://aistudio.google.com")
            )
        ),
        ShortcutFolder(
            id = "social", title = "Social", icon = R.drawable.broken_user,
            sites = listOf(
                Shortcut("WhatsApp Web", "https://web.whatsapp.com"),
                Shortcut("Telegram Web", "https://web.telegram.org/k/"),
                Shortcut("X", "https://x.com"),
                Shortcut("Reddit", "https://www.reddit.com"),
                Shortcut("Discord", "https://discord.com/app"),
                Shortcut("Instagram", "https://www.instagram.com"),
                Shortcut("Facebook", "https://www.facebook.com"),
                Shortcut("TikTok", "https://www.tiktok.com"),
                Shortcut("Bluesky", "https://bsky.app")
            )
        ),
        ShortcutFolder(
            id = "video", title = "Video", icon = R.drawable.broken_video,
            sites = listOf(
                Shortcut("YouTube", "https://www.youtube.com"),
                Shortcut("Twitch", "https://www.twitch.tv"),
                Shortcut("Netflix", "https://www.netflix.com"),
                Shortcut("Prime Video", "https://www.primevideo.com"),
                Shortcut("Disney+", "https://www.disneyplus.com"),
                Shortcut("Dailymotion", "https://www.dailymotion.com"),
                Shortcut("Vimeo", "https://vimeo.com"),
                Shortcut("Arte", "https://www.arte.tv")
            )
        ),
        ShortcutFolder(
            id = "adult", title = "Adult", icon = R.drawable.broken_star_solid,
            sites = listOf(
                Shortcut("Pornhub", "https://www.pornhub.com"),
                Shortcut("XNXX", "https://www.xnxx.com"),
                Shortcut("XVideos", "https://www.xvideos.com"),
                Shortcut("xHamster", "https://xhamster.com"),
                Shortcut("ePorner", "https://www.eporner.com"),
                Shortcut("Noodlemagazine", "https://noodlemagazine.com"),
                Shortcut("SpankBang", "https://spankbang.com"),
                Shortcut("Eporner Magazines", "https://www.eporner.com/magazines/"),
                Shortcut("Motherless", "https://motherless.com")
            )
        ),
        ShortcutFolder(
            id = "music", title = "Music", icon = R.drawable.broken_music,
            sites = listOf(
                Shortcut("Spotify Web", "https://open.spotify.com"),
                Shortcut("YouTube Music", "https://music.youtube.com"),
                Shortcut("Deezer", "https://www.deezer.com"),
                Shortcut("SoundCloud", "https://soundcloud.com"),
                Shortcut("Bandcamp", "https://bandcamp.com")
            )
        ),
        ShortcutFolder(
            id = "news", title = "News", icon = R.drawable.broken_document,
            sites = listOf(
                Shortcut("Google News", "https://news.google.com"),
                Shortcut("Hacker News", "https://news.ycombinator.com"),
                Shortcut("Le Monde", "https://www.lemonde.fr"),
                Shortcut("BBC News", "https://www.bbc.com/news"),
                Shortcut("Reuters", "https://www.reuters.com"),
                Shortcut("France 24", "https://www.france24.com")
            )
        ),
        ShortcutFolder(
            id = "tools", title = "Tools", icon = R.drawable.broken_cpu,
            sites = listOf(
                Shortcut("Wikipedia", "https://www.wikipedia.org"),
                Shortcut("Google Translate", "https://translate.google.com"),
                Shortcut("Internet Archive", "https://archive.org"),
                Shortcut("Speedtest", "https://www.speedtest.net"),
                Shortcut("OpenStreetMap", "https://www.openstreetmap.org"),
                Shortcut("Weather", "https://weather.com")
            )
        )
    )
}
