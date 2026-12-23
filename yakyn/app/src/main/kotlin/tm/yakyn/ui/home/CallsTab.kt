package tm.yakyn.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tm.yakyn.LocalGraph
import tm.yakyn.R
import tm.yakyn.data.CallResult
import tm.yakyn.data.CallRow
import tm.yakyn.ui.Go
import tm.yakyn.ui.dayName
import tm.yakyn.ui.clock
import tm.yakyn.ui.describeCall
import tm.yakyn.ui.duration
import tm.yakyn.ui.parts.Avatar
import tm.yakyn.ui.parts.Emptiness
import tm.yakyn.ui.parts.Glyph
import tm.yakyn.ui.parts.IconButton
import tm.yakyn.ui.parts.LightButton
import tm.yakyn.ui.sameDay
import tm.yakyn.ui.theme.Type
import tm.yakyn.ui.theme.Yakyn

@Composable
internal fun CallsTab(go: Go, onFindPeople: () -> Unit) {
    val graph = LocalGraph.current
    val context = LocalContext.current
    val calls by remember { graph.database.messages().watchCalls() }.collectAsState(null)
    val present by graph.present.collectAsState()
    val days = calls?.fold(mutableListOf<MutableList<CallRow>>()) { days, call ->
        val last = days.lastOrNull()?.last()
        if (last != null && sameDay(last.message.at, call.message.at)) days.last() += call else days += mutableListOf(call)
        days
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = homePadding()) {
        item("title") { HomeTitle(stringResource(R.string.tab_calls)) }
        if (days != null && days.isEmpty()) item("empty") {
            Emptiness(R.drawable.ph_phone, stringResource(R.string.no_calls), stringResource(R.string.no_calls_text), Modifier.padding(top = 48.dp)) {
                LightButton(stringResource(R.string.see_who_is_near), icon = R.drawable.ph_broadcast, onClick = onFindPeople)
            }
        }
        for (day in days.orEmpty()) {
            item("day ${day.first().message.id}") {
                Text(context.dayName(day.first().message.at), Modifier.padding(start = 22.dp, top = 16.dp, bottom = 6.dp), style = Type.heading)
            }
            items(day, key = { it.message.id }) { call ->
                val message = call.message
                Row(
                    Modifier.animateItem().fillMaxWidth().clickable { go.chat(message.chat) }.padding(start = 18.dp, end = 10.dp, top = 9.dp, bottom = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically,
                ) {
                    Avatar(call.name ?: "?", call.avatar, call.accent, 54.dp, lit = message.chat in present, group = call.isGroup)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        val missed = message.callResult == CallResult.Missed
                        val color = if (missed) Yakyn.palette.danger else Yakyn.palette.soft
                        Text(call.name ?: "?", style = Type.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Glyph(callIcon(message), color, size = 16.dp)
                            Text(
                                if (message.durationMs > 0) duration(message.durationMs) else context.describeCall(message),
                                style = Type.small, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    Text(context.clock(message.at), style = Type.tiny, color = Yakyn.palette.faint)
                    IconButton(
                        if (message.callVideo) R.drawable.ph_video_camera else R.drawable.ph_phone,
                        stringResource(R.string.call_again), tint = Yakyn.light.text(),
                    ) { go.call(message.chat, message.callVideo) }
                }
            }
        }
    }
}
