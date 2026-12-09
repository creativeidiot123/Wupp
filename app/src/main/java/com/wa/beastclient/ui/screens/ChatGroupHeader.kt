package com.wa.beastclient.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.wa.beastclient.R
import com.wa.beastclient.data.db.ChatEntity
import com.wa.beastclient.domain.contacts.ParticipantDisplayResolver
import com.wa.beastclient.ui.ResolvedParticipantUi
import com.wa.beastclient.ui.theme.LocalWaColors
import com.wa.beastclient.ui.theme.groupSenderBubbleTint
import java.text.NumberFormat

/** One face in the group header's avatar stack. */
@Immutable
internal data class GroupHeaderMember(
    /** Canonical jid: the same key the group bubbles colour senders by. */
    val jid: String,
    val avatarPath: String?,
    val isOnline: Boolean
)

/** What the group header shows: member count, who's online, and up to five faces. */
@Immutable
internal data class GroupHeaderSummary(
    val memberCount: Int = 0,
    val onlineCount: Int = 0,
    val faces: List<GroupHeaderMember> = emptyList()
)

/**
 * Last summary per group, so reopening a group shows the faces and member count on the first
 * frame. "Online" isn't kept: it would be stale by then, and comes back once members reload.
 */
internal object GroupHeaderCache {
    private val cache = android.util.LruCache<String, GroupHeaderSummary>(64)
    fun get(chatJid: String): GroupHeaderSummary? = cache.get(chatJid)
    fun put(chatJid: String, summary: GroupHeaderSummary) {
        cache.put(
            chatJid,
            summary.copy(onlineCount = 0, faces = summary.faces.map { it.copy(isOnline = false) })
        )
    }
}

/**
 * Builds the header summary from data the phone already has. Nothing here asks WhatsApp for
 * anything: "online" only counts members whose presence already reached us (people whose own
 * chat you opened this session) plus whoever is typing in the group right now.
 */
internal fun buildGroupHeaderSummary(
    members: List<String>,
    participantMeta: Map<String, ResolvedParticipantUi>,
    chatsByJid: Map<String, ChatEntity>,
    typingJid: String,
    ownJid: String,
    ownLid: String,
    lidToPn: Map<String, String>
): GroupHeaderSummary {
    val clean = members
        .map { ParticipantDisplayResolver.stripDevice(it) }
        .filter { it.isNotBlank() }
        .distinct()
    if (clean.isEmpty()) return GroupHeaderSummary()
    val typing = ParticipantDisplayResolver.stripDevice(typingJid)
    val others = ArrayList<GroupHeaderMember>(clean.size)
    for (jid in clean) {
        val meta = ParticipantDisplayResolver.lookupMeta(jid, participantMeta, lidToPn)
        val alt = meta?.altJid.orEmpty()
        val isSelf = meta?.isSelf == true || ParticipantDisplayResolver.isSelfParticipant(
            rawJid = jid,
            altJid = alt,
            ownJid = ownJid,
            ownLid = ownLid,
            lidToPn = lidToPn
        )
        if (isSelf) continue
        val canonical = ParticipantDisplayResolver.resolveCanonicalJid(jid, meta, lidToPn).ifBlank { jid }
        val ids = listOf(jid, canonical, alt, lidToPn[jid].orEmpty()).filter { it.isNotBlank() }.distinct()
        val online = ids.any { chatsByJid[it]?.isOnline == true } ||
            (typing.isNotBlank() && typing in ids)
        val avatar = meta?.avatarPath?.takeIf { it.isNotBlank() }
            ?: ids.firstNotNullOfOrNull { id -> chatsByJid[id]?.avatarPath?.takeIf { it.isNotBlank() } }
        others += GroupHeaderMember(jid = canonical, avatarPath = avatar, isOnline = online)
    }
    // Active people first, then people with a photo. The sort is stable, so the group's own
    // order holds within each step and faces don't shuffle on every update.
    val faces = others
        .sortedWith(
            compareByDescending<GroupHeaderMember> { it.isOnline }
                .thenByDescending { it.avatarPath != null }
        )
        .take(GROUP_HEADER_MAX_FACES)
    return GroupHeaderSummary(
        memberCount = clean.size,
        onlineCount = others.count { it.isOnline },
        faces = faces
    )
}

/**
 * Centred group header: a stack of faces (the group's photo first when it has one, then
 * members, active people first with a green dot), then the name and a line under it.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun GroupChatHeaderContent(
    chatJid: String,
    title: String,
    groupAvatarPath: String?,
    hideAvatars: Boolean,
    summary: GroupHeaderSummary,
    ringColor: Color,
    onAvatarClick: () -> Unit,
    onOpenInfo: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: @Composable () -> Unit
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        FaceStack(
            chatJid = chatJid,
            groupPhotoPath = groupAvatarPath?.takeIf { !hideAvatars && it.isNotBlank() },
            faces = summary.faces,
            hideAvatars = hideAvatars,
            ringColor = ringColor,
            modifier = Modifier
                .clip(CircleShape)
                .clickable(onClick = onAvatarClick)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Column(
            modifier = Modifier
                .clip(MaterialTheme.shapes.small)
                .clickable(onClick = onOpenInfo)
                .padding(horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMediumEmphasized,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            subtitle()
        }
    }
}

/** "1,248 members · 36 online", with the online part in the accent colour. */
@Composable
internal fun GroupHeaderCountLine(summary: GroupHeaderSummary) {
    val locale = LocalConfiguration.current.locales[0]
    val format = remember(locale) { NumberFormat.getIntegerInstance(locale) }
    val members = pluralStringResource(
        R.plurals.invite_link_members,
        summary.memberCount,
        format.format(summary.memberCount)
    )
    val online = if (summary.onlineCount > 0) {
        pluralStringResource(
            R.plurals.chat_group_online_count,
            summary.onlineCount,
            format.format(summary.onlineCount)
        )
    } else {
        null
    }
    val accent = MaterialTheme.colorScheme.primary
    val text = remember(members, online, accent) {
        buildAnnotatedString {
            append(members)
            if (online != null) {
                append(" · ")
                withStyle(SpanStyle(color = accent)) { append(online) }
            }
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center
    )
}

private const val GROUP_HEADER_MAX_FACES = 5
private val GroupHeaderFaceSize: Dp = 32.dp
private val GroupHeaderFaceOverlap: Dp = 10.dp
private val GroupHeaderRing: Dp = 2.dp

/**
 * Overlapping faces. A group with a photo leads with it, then up to four members; a group
 * without one shows up to five members. Before members load, the group's own picture (or its
 * placeholder) stands alone.
 */
@Composable
private fun FaceStack(
    chatJid: String,
    groupPhotoPath: String?,
    faces: List<GroupHeaderMember>,
    hideAvatars: Boolean,
    ringColor: Color,
    modifier: Modifier = Modifier
) {
    val themePrimary = MaterialTheme.colorScheme.primary
    val isDark = LocalWaColors.current.isDark
    val leadWithGroup = groupPhotoPath != null || faces.isEmpty()
    val members = faces.take(if (leadWithGroup) GROUP_HEADER_MAX_FACES - 1 else GROUP_HEADER_MAX_FACES)
    val total = members.size + if (leadWithGroup) 1 else 0
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(-GroupHeaderFaceOverlap)
    ) {
        if (leadWithGroup) {
            StackedFace(zIndex = total.toFloat(), ringColor = ringColor, isOnline = false) {
                ContactAvatar(
                    jid = chatJid,
                    avatarPath = groupPhotoPath,
                    isGroup = true,
                    size = GroupHeaderFaceSize,
                    hideAvatar = hideAvatars,
                    shape = CircleShape
                )
            }
        }
        members.forEachIndexed { index, face ->
            // Keyed by person, so a face keeps its loaded photo when someone comes online and the
            // order changes.
            key(face.jid) {
                val scheme = remember(face.jid, themePrimary, isDark) {
                    groupSenderBubbleTint(face.jid, themePrimary, isDark).scheme
                }
                val position = index + if (leadWithGroup) 1 else 0
                StackedFace(zIndex = (total - position).toFloat(), ringColor = ringColor, isOnline = face.isOnline) {
                    ContactAvatar(
                        jid = face.jid,
                        avatarPath = if (hideAvatars) null else face.avatarPath,
                        isGroup = false,
                        size = GroupHeaderFaceSize,
                        hideAvatar = hideAvatars,
                        placeholderColors = scheme
                    )
                }
            }
        }
    }
}

/** One face in the stack: a ring in the bar colour, and a green dot when the person is online. */
@Composable
private fun StackedFace(
    zIndex: Float,
    ringColor: Color,
    isOnline: Boolean,
    avatar: @Composable () -> Unit
) {
    // Earlier faces sit on top, so every face keeps its end side (and its dot) in view.
    Box(modifier = Modifier.zIndex(zIndex)) {
        Box(
            modifier = Modifier
                .size(GroupHeaderFaceSize + GroupHeaderRing * 2)
                .clip(CircleShape)
                .background(ringColor)
                .padding(GroupHeaderRing)
        ) {
            avatar()
        }
        if (isOnline) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(11.dp)
                    .clip(CircleShape)
                    .background(ONLINE_DOT_GREEN)
                    .border(2.dp, ringColor, CircleShape)
            )
        }
    }
}
