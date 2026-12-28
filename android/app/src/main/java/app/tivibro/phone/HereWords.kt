/* What the app says about a TV, said about TiviBro on this phone (local/Local.kt).  The screens are the same for both,
   and "Watch on TV" or "The TV didn't answer" made no sense for the phone in the hand.  Used by [I18n.t] while This
   phone's own screens are on ([I18n.here]); a text that isn't here stays as it is. */
package app.tivibro.phone

/** The text for this phone in the language in use, its {x} still to fill, or null when [s] says nothing about a TV. */
internal fun hereWord(s: String): String? = when (s) {
    "The TV didn't answer.  Is it on, and on the same network?",
    "The TV didn't answer.",
    "TiviBro on the TV didn't answer in time.  Is it open?",
    "TiviBro isn't on the TV's screen.",
    "TiviBro didn't start the editor.  Is TiviBro open on the TV?",
    "The TV didn't answer.  Nothing was changed.",
    "The TV sent no backup." -> tr("TiviBro didn't answer.  Try again.")
    "The TV said no" -> tr("That didn't work")
    "On the TV",
    "On the TV now",
    "on TV" -> tr("Playing")
    "Watch on TV",
    "Play on TV",
    "Play on the TV",
    "Open TiviBro on the TV" -> tr("Play")
    "Resume on TV" -> tr("Resume")
    "Watch on TV from the start" -> tr("Play from the start")
    "Asking the TV…",
    "Connecting to the TV…",
    "Getting the description from the TV…",
    "Getting My media from the TV…",
    "Checking the login on the TV…" -> tr("Loading…")
    "Getting the channel list from the TV…",
    "The TV is logging in and loading the channels.  This can take a minute…" -> tr("Loading the channels…")
    "The TV is looking through its guide for movies…" -> tr("Looking for movies in the guide…")
    "Reminder set on the TV" -> tr("Reminder set")
    "Reminder set on the TV for {x}" -> tr("Reminder set for {x}")
    "Reminder set on the TV for {x} on {y}" -> tr("Reminder set for {x} on {y}")
    "Playing {x} on the TV" -> tr("Playing {x}")
    "Add to the TV" -> tr("Add the playlist")
    "Switch the TV to it when it is added",
    "Switch the TV to it when it's added" -> tr("Switch to it when it is added")
    "Hide on the TV" -> tr("Hide this channel")
    "Restored {x} playlist(s).  TiviBro is restarting on the TV." -> tr("Restored {x} playlist(s).  TiviBro is starting again.")
    "Added to Favorites on the TV" -> tr("Added to Favorites")
    "Not on the TV's channels.",
    "not on the TV's channels" -> tr("Not in your channels")
    "On the TV's channels" -> tr("In your channels")
    "Nothing is playing on the TV." -> tr("Nothing is playing.")
    "TiviBro on the TV is busy (a big playlist can take a few minutes).  Try again when it's done.",
    "TiviBro on the TV is busy, for example loading a big playlist.  What you press here goes through when it's done; volume works now." -> tr("TiviBro is busy, for example loading a big playlist.  Try again when it's done.")
    "{x} has no playlist yet.  Pick how to set it up: everything happens on the TV by itself." -> tr("{x} has no playlist yet.  Pick how to set it up.")
    "The backup from {y} ({z}).  TiviBro restarts on the TV." -> tr("The backup from {y} ({z}).  TiviBro starts again with it.")
    "This category is locked.  Open it on the TV with the PIN." -> tr("This category is locked with your PIN.")
    "Restore points on the TV" -> tr("Restore points")
    "No restore points on the TV yet." -> tr("No restore points yet.")
    else -> null
}
