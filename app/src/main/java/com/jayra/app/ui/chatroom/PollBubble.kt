package com.jayra.app.ui.chatroom

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.model.Poll
import com.jayra.app.model.PollOption
import com.jayra.app.model.Vote
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.theme.JayraDarkChatBg
import com.jayra.app.ui.theme.JayraLightChatBg
import com.jayra.app.ui.theme.JayraTheme
import io.github.alexzhirkevich.cupertino.icons.CupertinoIcons
import io.github.alexzhirkevich.cupertino.icons.outlined.*

@Composable
fun PollBubble(
    poll: Poll,
    onVote: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    currentUserId: String? = null
) {
    val haptic = LocalHapticFeedback.current
    val isDark = IosColors.isDark
    val cardBg = if (isDark) Color(0xFF1C1C1E) else Color.White
    val progressTrack = if (isDark) Color.White.copy(alpha = 0.12f) else Color(0xFFE5E5EA)

    val myInitialVotes = if (currentUserId != null) {
        poll.votes.filter { it.userId == currentUserId }.map { it.optionIndex }.toSet()
    } else {
        poll.votes.map { it.optionIndex }.toSet()
    }
    var userVotedIndices by remember(poll.id, poll.votes, currentUserId) {
        mutableStateOf(myInitialVotes)
    }
    val hasVoted = userVotedIndices.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(cardBg)
            .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(16.dp))
            .animateContentSize(spring(dampingRatio = 0.85f, stiffness = 380f))
            .padding(14.dp)
            .testTag("poll_bubble_${poll.id}")
    ) {
        // Header badge
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            IosIcon(
                imageVector = IosSymbols.ChartBar,
                contentDescription = null,
                tint = IosColors.blue,
                modifier = Modifier.size(14.dp)
            )
            IosText(
                text = when {
                    poll.isQuiz -> "Kuis"
                    poll.isAnonymous -> "Polling Anonim"
                    else -> "Polling"
                },
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = IosColors.blue,
                letterSpacing = (-0.1).sp
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Question
        IosText(
            text = poll.question,
            fontSize = 16.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            color = IosColors.label,
            lineHeight = 21.sp,
            modifier = Modifier.testTag("poll_question_text")
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Options List (Telegram iOS spring bars)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            poll.options.forEachIndexed { index, option ->
                val isSelected = userVotedIndices.contains(index)
                val percentage = poll.percentageFor(index).coerceIn(0f, 1f)
                val percentageInt = (percentage * 100).toInt()
                val animatedPct by animateFloatAsState(
                    targetValue = if (hasVoted) percentage else 0f,
                    animationSpec = spring(dampingRatio = 0.84f, stiffness = 300f),
                    label = "poll_bar_$index"
                )

                val isCorrectQuiz = poll.isQuiz && poll.correctOptionIndex == index
                val isWrongQuiz = poll.isQuiz && isSelected && poll.correctOptionIndex != null && poll.correctOptionIndex != index
                val accent = when {
                    isCorrectQuiz -> IosColors.green
                    isWrongQuiz -> IosColors.red
                    isSelected -> IosColors.blue
                    else -> IosColors.blue.copy(alpha = 0.55f)
                }

                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val rowBg by animateColorAsState(
                    targetValue = if (pressed) IosColors.pressHighlight else Color.Transparent,
                    animationSpec = tween(90),
                    label = "poll_press"
                )
                val badgeScale by animateFloatAsState(
                    targetValue = if (isSelected || (hasVoted && isCorrectQuiz)) 1f else 0.94f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
                    label = "poll_badge_pop"
                )

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(rowBg)
                        .clickable(
                            enabled = !hasVoted || poll.allowMultiple,
                            interactionSource = interaction,
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (poll.allowMultiple) {
                                userVotedIndices = if (isSelected) {
                                    userVotedIndices - index
                                } else {
                                    userVotedIndices + index
                                }
                                onVote(index)
                            } else if (!hasVoted) {
                                userVotedIndices = setOf(index)
                                onVote(index)
                            }
                        }
                        .padding(vertical = 6.dp, horizontal = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val indicatorShape = if (poll.allowMultiple && !hasVoted) RoundedCornerShape(6.dp) else CircleShape
                        val filled = hasVoted && (isCorrectQuiz || isWrongQuiz || isSelected)
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer {
                                    scaleX = badgeScale
                                    scaleY = badgeScale
                                }
                                .clip(indicatorShape)
                                .background(
                                    when {
                                        filled -> accent
                                        hasVoted -> progressTrack
                                        else -> Color.Transparent
                                    }
                                )
                                .border(
                                    width = if (hasVoted) 0.dp else 1.7.dp,
                                    color = if (hasVoted) Color.Transparent else if (isSelected) IosColors.blue else IosColors.iconMuted,
                                    shape = indicatorShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isCorrectQuiz && hasVoted) {
                                IosIcon(IosSymbols.Checkmark, "Benar", tint = Color.White, modifier = Modifier.size(12.dp))
                            } else if (isWrongQuiz && hasVoted) {
                                IosIcon(CupertinoIcons.Default.Xmark, "Salah", tint = Color.White, modifier = Modifier.size(11.dp))
                            } else if (isSelected && hasVoted) {
                                IosIcon(IosSymbols.Checkmark, "Dipilih", tint = Color.White, modifier = Modifier.size(12.dp))
                            }
                        }

                        Spacer(modifier = Modifier.width(10.dp))

                        IosText(
                            text = option.text,
                            fontSize = 15.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            color = when {
                                hasVoted && isCorrectQuiz -> IosColors.green
                                hasVoted && isWrongQuiz -> IosColors.red
                                else -> IosColors.label
                            },
                            modifier = Modifier.weight(1f)
                        )

                        if (hasVoted) {
                            Spacer(modifier = Modifier.width(8.dp))
                            IosText(
                                text = "$percentageInt%",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected || isCorrectQuiz || isWrongQuiz) accent else IosColors.secondaryLabel,
                                tabular = true
                            )
                        }
                    }

                    if (hasVoted) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 32.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(progressTrack)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(animatedPct.coerceAtLeast(if (percentage > 0f) 0.04f else 0f))
                                    .height(6.dp)
                                    .clip(CircleShape)
                                    .background(accent)
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        IosDivider()
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IosText(
                text = "${poll.totalVotes} suara",
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = IosColors.secondaryLabel,
                tabular = true
            )
            IosText(
                text = if (poll.isAnonymous) "Suara bersifat rahasia" else "Suara terlihat",
                fontSize = 12.sp,
                color = IosColors.secondaryLabel
            )
        }
    }
}

@Preview(name = "Poll Bubble Light", showBackground = true)
@Composable
private fun PollBubbleLightPreview() {
    JayraTheme(darkTheme = false) {
        Box(modifier = Modifier.background(JayraLightChatBg).padding(16.dp)) {
            PollBubble(
                poll = Poll(
                    id = "p1",
                    question = "Kapan kita mulai rilis Fase 14?",
                    options = listOf(
                        PollOption(text = "Hari ini juga", voteCount = 5),
                        PollOption(text = "Besok pagi", voteCount = 2),
                        PollOption(text = "Minggu depan", voteCount = 1)
                    ),
                    isAnonymous = true,
                    allowMultiple = false
                )
            )
        }
    }
}

@Preview(name = "Poll Bubble Dark", showBackground = true)
@Composable
private fun PollBubbleDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box(modifier = Modifier.background(JayraDarkChatBg).padding(16.dp)) {
            PollBubble(
                poll = Poll(
                    id = "p2",
                    question = "Bahasa pemrograman utama Android modern?",
                    options = listOf(
                        PollOption(text = "Kotlin", voteCount = 10),
                        PollOption(text = "Java", voteCount = 2),
                        PollOption(text = "Dart", voteCount = 1)
                    ),
                    isAnonymous = false,
                    isQuiz = true,
                    correctOptionIndex = 0,
                    votes = listOf(Vote(userId = "me", optionIndex = 0))
                )
            )
        }
    }
}
