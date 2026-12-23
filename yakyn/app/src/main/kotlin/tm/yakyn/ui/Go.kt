package tm.yakyn.ui

import tm.yakyn.core.PeerId

/** Where one can go from a screen. */
interface Go {
    fun back()
    fun chat(id: String)
    fun person(id: PeerId)
    fun group(id: String)
    fun newChat()
    fun newGroup()
    fun editProfile()
    fun settings(section: Section)
    fun gallery(chat: String, message: String)
    fun call(chat: String, video: Boolean)
}

enum class Section { Privacy, Blocked, Appearance, Notifications, Network, About }
