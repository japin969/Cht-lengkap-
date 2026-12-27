package com.jayra.app.ui.chatroom

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jayra.app.model.Checklist
import com.jayra.app.model.ChecklistItem
import com.jayra.app.model.ChecklistStrings
import com.jayra.app.ui.ios.IosColors
import com.jayra.app.ui.ios.IosDivider
import com.jayra.app.ui.ios.IosIcon
import com.jayra.app.ui.ios.IosSymbols
import com.jayra.app.ui.ios.IosText
import com.jayra.app.ui.theme.JayraBubbleInDark
import com.jayra.app.ui.theme.JayraBubbleOutLight
import com.jayra.app.ui.theme.JayraTheme
import com.jayra.app.ui.theme.SFProFontFamily

@Composable
fun ChecklistBubble(
    checklist: Checklist,
    strings: ChecklistStrings = ChecklistStrings(),
    onToggleItem: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val isDark = IosColors.isDark
    val primaryTextColor = IosColors.label
    val completedTextColor = IosColors.secondaryLabel
    val trackColor = if (isDark) Color.White.copy(alpha = 0.14f) else IosColors.blue.copy(alpha = 0.14f)
    val rowGroupBg = if (isDark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.035f)

    val isAllCompleted = checklist.totalCount > 0 && checklist.completedCount == checklist.totalCount
    val accentColor by animateColorAsState(
        targetValue = if (isAllCompleted) IosColors.green else IosColors.blue,
        animationSpec = tween(durationMillis = 240),
        label = "checklist_accent_color"
    )
    val animatedProgress by animateFloatAsState(
        targetValue = checklist.progressFraction.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.84f, stiffness = 360f),
        label = "checklist_progress"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .testTag("checklist_bubble_${checklist.id}"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Header Badge + Progress Pill
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                modifier = Modifier.weight(1f)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(accentColor),
                    contentAlignment = Alignment.Center
                ) {
                    IosIcon(
                        imageVector = IosSymbols.Checklist,
                        contentDescription = strings.bubbleBadgeLabel,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
                IosText(
                    text = strings.bubbleBadgeLabel.uppercase(),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 0.5.sp,
                    color = accentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentColor.copy(alpha = 0.14f))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("checklist_progress_badge_${checklist.id}"),
                contentAlignment = Alignment.Center
            ) {
                IosText(
                    text = "${checklist.completedCount}/${checklist.totalCount} ${strings.completedProgressSuffix}",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accentColor,
                    tabular = true
                )
            }
        }

        // Title
        IosText(
            text = checklist.title,
            fontSize = 16.sp,
            lineHeight = 21.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            color = primaryTextColor,
            modifier = Modifier.testTag("checklist_title_${checklist.id}")
        )

        // Smooth Capsule Progress Track (no Material3)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(CircleShape)
                .background(trackColor)
                .testTag("checklist_progress_bar_${checklist.id}")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                    .height(5.dp)
                    .clip(CircleShape)
                    .background(accentColor)
            )
        }

        // Inset Grouped Interactive Task Rows (iOS Reminders x Telegram feel)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(rowGroupBg)
                .border(0.5.dp, IosColors.hairlineBorder, RoundedCornerShape(12.dp))
        ) {
            checklist.items.forEachIndexed { index, item ->
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val rowHighlight by animateColorAsState(
                    targetValue = if (pressed) IosColors.pressHighlight else Color.Transparent,
                    animationSpec = tween(90),
                    label = "checklist_row_press"
                )
                val circleScale by animateFloatAsState(
                    targetValue = if (item.isDone) 1f else 0.94f,
                    animationSpec = spring(dampingRatio = 0.55f, stiffness = 520f),
                    label = "checklist_circle_pop"
                )
                val circleColor by animateColorAsState(
                    targetValue = if (item.isDone) IosColors.green else Color.Transparent,
                    animationSpec = tween(160),
                    label = "checklist_circle_bg"
                )
                val circleBorder by animateColorAsState(
                    targetValue = if (item.isDone) IosColors.green else IosColors.blue,
                    animationSpec = tween(160),
                    label = "checklist_circle_border"
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 46.dp)
                        .background(rowHighlight)
                        .clickable(
                            interactionSource = interaction,
                            indication = null
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onToggleItem(item.id)
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("checklist_item_row_${item.id}"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = circleScale
                                scaleY = circleScale
                            }
                            .clip(CircleShape)
                            .background(circleColor)
                            .border(1.7.dp, circleBorder, CircleShape)
                            .testTag("checklist_checkbox_${item.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (item.isDone) {
                            IosIcon(
                                imageVector = IosSymbols.Checkmark,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    BasicText(
                        text = item.text,
                        style = TextStyle(
                            fontFamily = SFProFontFamily,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                            fontWeight = if (item.isDone) FontWeight.Normal else FontWeight.Medium,
                            color = if (item.isDone) completedTextColor else primaryTextColor,
                            textDecoration = if (item.isDone) TextDecoration.LineThrough else TextDecoration.None
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                if (index < checklist.items.lastIndex) {
                    IosDivider(startIndent = 44.dp)
                }
            }
        }
    }
}

@Preview(name = "Checklist Bubble Light Mode", showBackground = true)
@Composable
private fun ChecklistBubbleLightPreview() {
    JayraTheme(darkTheme = false) {
        Box(modifier = Modifier.background(JayraBubbleOutLight).padding(12.dp)) {
            ChecklistBubble(
                checklist = Checklist(
                    id = "preview_cl_light",
                    title = "Persiapan Rilis Jayra v2.5",
                    items = listOf(
                        ChecklistItem(id = "t1", text = "Audit aturan keamanan Firestore", isDone = true),
                        ChecklistItem(id = "t2", text = "Uji komponen Compose Light & Dark", isDone = true),
                        ChecklistItem(id = "t3", text = "Publikasi catatan pembaruan tim", isDone = false)
                    )
                ),
                onToggleItem = {}
            )
        }
    }
}

@Preview(name = "Checklist Bubble Dark Mode", showBackground = true)
@Composable
private fun ChecklistBubbleDarkPreview() {
    JayraTheme(darkTheme = true) {
        Box(modifier = Modifier.background(JayraBubbleInDark).padding(12.dp)) {
            ChecklistBubble(
                checklist = Checklist(
                    id = "preview_cl_dark",
                    title = "Checklist Sprint Mingguan",
                    items = listOf(
                        ChecklistItem(id = "d1", text = "Sinkronisasi realtime daftar tugas", isDone = true),
                        ChecklistItem(id = "d2", text = "Verifikasi unit test Robolectric", isDone = false)
                    )
                ),
                onToggleItem = {}
            )
        }
    }
}
