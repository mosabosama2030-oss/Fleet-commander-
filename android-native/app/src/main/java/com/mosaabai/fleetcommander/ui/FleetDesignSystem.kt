package com.mosaabai.fleetcommander.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Shared visual tokens for the Premium Command Center direction.
 *
 * Presentation only: these values do not change state, economics,
 * permissions, or operational behavior.
 */
object FleetDesignTokens {
    val Canvas = Color(0xFF071018)
    val CanvasRaised = Color(0xFF0A1721)
    val Surface = Color(0xFF0D1B25)
    val SurfaceSoft = Color(0xFF10232E)
    val SurfaceRaised = Color(0xFF142A36)
    val Border = Color(0xFF253D49)
    val BorderStrong = Color(0xFF34525F)

    val TextPrimary = Color(0xFFEDF5F6)
    val TextSecondary = Color(0xFFC7D7DC)
    val TextMuted = Color(0xFF9DB1BA)

    val Accent = Color(0xFF58E7D1)
    val AccentStrong = Color(0xFF2AC9B4)
    val AccentSoft = Color(0xFF123B3D)
    val Intelligence = Color(0xFFA995FF)
    val Success = Color(0xFF8FE0B8)
    val Warning = Color(0xFFFFC777)
    val Danger = Color(0xFFFF929F)
    val DangerSoft = Color(0xFF351F2B)
    val Info = Color(0xFF8FC8FF)

    val CardRadius = 24.dp
    val PanelRadius = 18.dp
    val ControlRadius = 14.dp
    val CardShape = RoundedCornerShape(CardRadius)
    val PanelShape = RoundedCornerShape(PanelRadius)
    val ControlShape = RoundedCornerShape(ControlRadius)

    val PageGutter = 16.dp
    val CardPadding = 18.dp
    val SectionGap = 12.dp
    val MinimumTouchTarget = 48.dp
}
