package com.mitahv.mobile

import androidx.compose.ui.graphics.Color

internal enum class ArtPalette(val ground: Color, val ink: Color, val glint: Color) {
    Ember(Color(0xFF522A27), Color(0xFFFF975E), Color(0xFFFFE5AB)),
    Frost(Color(0xFF173E58), Color(0xFF70CCF3), Color(0xFFDCF8FF)),
    Storm(Color(0xFF3C315B), Color(0xFFBD9DF9), Color(0xFFF8E9FF)),
    Gale(Color(0xFF19474A), Color(0xFF79D9D2), Color(0xFFE0FFF2)),
    Light(Color(0xFF4D3B22), Color(0xFFF2BC62), Color(0xFFFFF0C0)),
    Shadow(Color(0xFF372747), Color(0xFFC398D7), Color(0xFFF8DFF9)),
    Arcane(Color(0xFF303356), Color(0xFFA7AFEF), Color(0xFFE7ECFF)),
    Life(Color(0xFF542E3C), Color(0xFFF7959C), Color(0xFFFFE3D8)),
    Spirit(Color(0xFF1D453A), Color(0xFF7DD6A5), Color(0xFFDFFFF0)),
    Steel(Color(0xFF2E3C4A), Color(0xFFADCAD8), Color(0xFFEEF8FF)),
    Earth(Color(0xFF493629), Color(0xFFDAAA78), Color(0xFFFFE8C0)),
}
