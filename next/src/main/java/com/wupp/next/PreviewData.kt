package com.wupp.next

val previewAccounts = listOf(Account("personal", "Personal"), Account("work", "Work"))

// The group, contact and message IDs intentionally collide across accounts.
fun sampleChats(account: Account, now: Long): List<Pair<Chat, List<Message>>> {
    val work = account.id == "work"
    fun thread(chat: Chat, minutesAgo: Int, vararg turns: Pair<String, String>): Pair<Chat, List<Message>> {
        val history = turns.mapIndexed { index, (author, text) ->
            Message(chat.id, "m$index", now - (minutesAgo + turns.lastIndex - index) * 60_000L,
                text, author, if (author == "You") Delivery.Sent else Delivery.Incoming)
        }
        return chat to history
    }
    val group = Chat("compose", "Compose Developers", groupChat = true, pinned = work, unread = if (work) 3 else 0)
    val ada = Chat("ada", "Ada Lovelace", unread = if (work) 0 else 2)
    return if (work) listOf(
        thread(group, 2,
            "Grace Hopper" to "Has anyone tried the new spring for the filter chips?",
            "Ada Lovelace" to "Yes! It feels much better on a small screen.",
            "You" to "I’ll try it with the keyboard open too.",
            "Linus Torvalds" to "I’ve pushed the new layout. The list keeps its position when you go back.",
            "Grace Hopper" to "That fixed the jump for me 👏",
            "Ada Lovelace" to "Could we try the same change on the tablet layout?",
            "Grace Hopper" to "I can test the two-pane view this afternoon."
        ),
        thread(ada, 14, "Ada Lovelace" to "How did the demo go?", "You" to "They loved the new inbox!"),
        thread(Chat("engine", "Analytical Engine Club", true, unread = 4), 7,
            "Charles Babbage" to "I found a quicker way to sort the cards.",
            "Katherine Johnson" to "Bring the diagrams tomorrow."),
        thread(Chat("grace", "Grace Hopper"), 33, "Grace Hopper" to "Just sent the slides. Thanks again!"),
        thread(Chat("alan", "Alan Turing"), 82, "Alan Turing" to "The tests are green ✅")
    ) else listOf(
        thread(Chat("saved", "Saved Messages", pinned = true), 5, "You" to "Boarding pass · Gate B12"),
        thread(ada, 1, "You" to "Want to meet by the river?", "Ada Lovelace" to "Absolutely!",
            "Ada Lovelace" to "Coffee first? I know a little place nearby ☕"),
        thread(Chat("family", "Family", true, unread = 1), 4, "Maya" to "Sunday lunch at ours?"),
        thread(group, 23, "Linus Torvalds" to "Is anyone going to the meetup?",
            "You" to "I’ll be there!", "Grace Hopper" to "See you on Saturday."),
        thread(Chat("katherine", "Katherine Johnson"), 40, "Katherine Johnson" to "The sky is so clear tonight ✨"),
        thread(Chat("weekend", "Weekend Walks", true), 61, "Maya" to "Let’s take the trail along the lake.")
    )
}
