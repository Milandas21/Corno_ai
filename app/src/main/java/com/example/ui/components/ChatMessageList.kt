package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import com.example.R
import com.example.data.media.ImageCodec
import com.example.data.model.AiModelPreset
import com.example.data.model.ChatMessage
import com.example.data.model.MessageRole
import com.example.ui.theme.CornoElectricViolet
import com.example.ui.theme.CornoLogoShowcaseBg
import com.example.ui.theme.CornoLogoShowcaseEdge
import com.example.ui.theme.CornoLuminousCyan

@Composable
fun EditorialWelcomeCanvas(
    onStarterPrompt: (String) -> Unit,
    onStarterAttachPhoto: () -> Unit,
    onStarterCreateImage: (String) -> Unit,
    onStarterVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Column(
            modifier = Modifier.widthIn(max = 680.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            // Corno AI Brand Showcase Banner
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = CornoLogoShowcaseBg,
                border = BorderStroke(1.dp, CornoLogoShowcaseEdge),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .drawBehind {
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        CornoElectricViolet.copy(alpha = 0.28f),
                                        CornoLogoShowcaseBg.copy(alpha = 0f)
                                    ),
                                    center = Offset(size.width * 0.22f, size.height * 0.2f),
                                    radius = size.width * 0.55f
                                ),
                                radius = size.width * 0.55f,
                                center = Offset(size.width * 0.22f, size.height * 0.2f)
                            )
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        CornoLuminousCyan.copy(alpha = 0.24f),
                                        CornoLogoShowcaseBg.copy(alpha = 0f)
                                    ),
                                    center = Offset(size.width * 0.82f, size.height * 0.82f),
                                    radius = size.width * 0.5f
                                ),
                                radius = size.width * 0.5f,
                                center = Offset(size.width * 0.82f, size.height * 0.82f)
                            )
                        }
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.corno_ai_logo),
                        contentDescription = stringResource(R.string.auth_hero_content_desc),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.welcome_greeting),
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.welcome_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // 2x2 Editorial Starter Grid
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StarterCard(
                        icon = Icons.Rounded.Image,
                        title = "Analyze a photo",
                        subtitle = "Upload an image for Corno Pro vision insights",
                        onClick = onStarterAttachPhoto,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("starter_analyze_photo")
                    )
                    StarterCard(
                        icon = Icons.Rounded.Palette,
                        title = "Create artwork",
                        subtitle = "Generate luminous violet & cyan glass art in Corno Studio",
                        onClick = {
                            onStarterCreateImage(
                                "Futuristic minimalist glass sculpture glowing with electric violet and luminous cyan light arcs in a serene midnight studio"
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("starter_create_image")
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    StarterCard(
                        icon = Icons.Rounded.EditNote,
                        title = "Draft & refine",
                        subtitle = "Outline a clear, persuasive product brief",
                        onClick = {
                            onStarterPrompt(
                                "Help me outline a concise, persuasive one-page product brief for a mobile productivity tool. Include problem, target user, and 3 differentiators."
                            )
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("starter_draft_brief")
                    )
                    StarterCard(
                        icon = Icons.Rounded.GraphicEq,
                        title = "Voice brainstorm",
                        subtitle = "Speak naturally with live voice-to-text",
                        onClick = onStarterVoice,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("starter_voice_brainstorm")
                    )
                }
            }
        }
    }
}

@Composable
private fun StarterCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.size(34.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun ChatMessageStream(
    messages: List<ChatMessage>,
    isStreaming: Boolean,
    streamingText: String,
    streamingModelId: String,
    isGeneratingImage: Boolean,
    speakingMessageId: String?,
    onToggleReadAloud: (String, String) -> Unit,
    onOpenImageLightbox: (String) -> Unit,
    onCopiedFeedback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()

    val itemCount = messages.size + (if (isStreaming) 1 else 0) + (if (isGeneratingImage) 1 else 0)
    LaunchedEffect(itemCount, streamingText.length) {
        if (itemCount > 0) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .testTag("chat_message_list")
        ) {
            items(messages, key = { it.id.ifBlank { "${it.role}_${it.hashCode()}" } }) { message ->
                if (MessageRole.fromWire(message.role) == MessageRole.USER) {
                    UserMessageCard(
                        message = message,
                        onImageClick = { b64 -> onOpenImageLightbox(b64) }
                    )
                } else {
                    AssistantMessageBlock(
                        message = message,
                        isSpeaking = speakingMessageId == message.id,
                        onToggleReadAloud = {
                            val spokenBody = message.revisedPrompt?.takeIf { it.isNotBlank() }
                                ?.let { "${message.content}. $it" }
                                ?: message.content
                            onToggleReadAloud(message.id, spokenBody)
                        },
                        onImageClick = { b64 -> onOpenImageLightbox(b64) },
                        onCopiedFeedback = onCopiedFeedback
                    )
                }
            }

            if (isStreaming) {
                item(key = "streaming_assistant_row") {
                    StreamingAssistantBlock(
                        modelId = streamingModelId,
                        streamingText = streamingText
                    )
                }
            }

            if (isGeneratingImage) {
                item(key = "generating_image_row") {
                    GeneratingImagePlaceholderCard()
                }
            }
        }
    }
}

@Composable
private fun UserMessageCard(
    message: ChatMessage,
    onImageClick: (String) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp, 20.dp, 6.dp, 20.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.widthIn(max = 540.dp)
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!message.imageBase64.isNullOrBlank()) {
                    val bitmap = remember(message.imageBase64) {
                        ImageCodec.decodeCachedBitmap(message.imageBase64)
                    }
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.message_image_content_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onImageClick(message.imageBase64) }
                        )
                    }
                }
                if (message.content.isNotBlank()) {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun AssistantMessageBlock(
    message: ChatMessage,
    isSpeaking: Boolean,
    onToggleReadAloud: () -> Unit,
    onImageClick: (String) -> Unit,
    onCopiedFeedback: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val modelBadge = when (message.modelId) {
        AiModelPreset.IMAGE_MODEL_ID -> "Corno Studio"
        "dall-e-3" -> "Image Studio"
        else -> AiModelPreset.fromId(message.modelId).displayName
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Corno AI Assistant Header
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CornoLogoShowcaseBg,
                border = BorderStroke(1.dp, CornoLogoShowcaseEdge),
                modifier = Modifier.size(28.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.corno_ai_mark),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                )
            }
            Text(
                text = stringResource(R.string.message_assistant),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = modelBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        // Message body
        Column(
            modifier = Modifier.padding(start = 34.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!message.imageBase64.isNullOrBlank()) {
                val bitmap = remember(message.imageBase64) {
                    ImageCodec.decodeCachedBitmap(message.imageBase64)
                }
                if (bitmap != null) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 420.dp)
                    ) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = stringResource(R.string.message_image_content_desc),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clickable { onImageClick(message.imageBase64) }
                        )
                    }
                }
            }

            if (message.content.isNotBlank()) {
                FormattedMessageText(
                    content = message.content,
                    textColor = MaterialTheme.colorScheme.onBackground
                )
            }

            if (!message.revisedPrompt.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Text(
                        text = message.revisedPrompt,
                        style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Accessible Action Row: Read Aloud (TTS) & Copy
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onToggleReadAloud,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("read_aloud_button_${message.id}")
                ) {
                    Icon(
                        imageVector = if (isSpeaking) Icons.Rounded.StopCircle else Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = stringResource(
                            if (isSpeaking) R.string.message_stop_reading else R.string.message_read_aloud
                        ),
                        tint = if (isSpeaking) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(message.content))
                        onCopiedFeedback()
                    },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCopy,
                        contentDescription = stringResource(R.string.message_copy),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StreamingAssistantBlock(
    modelId: String,
    streamingText: String
) {
    val transition = rememberInfiniteTransition(label = "cursor_blink")
    val cursorAlpha by transition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(tween(520), RepeatMode.Reverse),
        label = "cursor_alpha"
    )
    val modelLabel = AiModelPreset.fromId(modelId).displayName

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = CornoLogoShowcaseBg,
                border = BorderStroke(1.dp, CornoLogoShowcaseEdge),
                modifier = Modifier.size(28.dp)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.corno_ai_mark),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                )
            }
            Text(
                text = stringResource(R.string.message_assistant),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    text = "$modelLabel · Live",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }

        Column(modifier = Modifier.padding(start = 34.dp)) {
            if (streamingText.isEmpty()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .alpha(cursorAlpha)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Text(
                        text = "Thinking…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                FormattedMessageText(
                    content = "$streamingText▍",
                    textColor = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
private fun GeneratingImagePlaceholderCard() {
    val transition = rememberInfiniteTransition(label = "image_shimmer")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "shimmer_alpha"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 34.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 360.dp)
                .aspectRatio(1f)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = pulse),
                                MaterialTheme.colorScheme.surfaceVariant,
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = pulse * 0.7f)
                            )
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Palette,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                    Text(
                        text = stringResource(R.string.message_generating_image),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
fun ImageLightboxDialog(
    imageBase64: String,
    onDismiss: () -> Unit
) {
    val bitmap = remember(imageBase64) { ImageCodec.decodeCachedBitmap(imageBase64) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.92f))
                .clickable(onClick = onDismiss)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = stringResource(R.string.message_image_content_desc),
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                )
            }
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 24.dp)
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.message_close_lightbox),
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
