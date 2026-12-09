package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Kitchen
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material.icons.outlined.LocalDrink
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ProductEntity
import com.example.ui.theme.PrimaryInk
import com.example.ui.theme.PureWhite

/**
 * Authentic product packaging graphic for Arokya & Hatsun dairy products,
 * styled per product SKU and pack size.
 */
@Composable
fun ProductPackagingImage(
    product: ProductEntity,
    modifier: Modifier = Modifier,
    size: Dp = 80.dp
) {
    val dynamicBadge = "${product.displayPackSize} • ${product.safeTrayCount}/tray"
    val nameLower = product.name.lowercase()
    val catLower = product.category.lowercase()
    val (backgroundBrush, accentColor, badgeText, categoryIcon, brandName) = when {
        // FULL CREAM MILK (Orange)
        nameLower.contains("full cream") || product.id.contains("FC") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFFEA580C), Color(0xFFC2410C))),
                Color(0xFFFFEDD5),
                dynamicBadge,
                Icons.Outlined.LocalDrink,
                "VJ DAIRY"
            )
        }
        // STANDARDIZED MILK (Green)
        nameLower.contains("standard") || product.id.contains("SM") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF1D5B37), Color(0xFF16472B))),
                Color(0xFFE8F1EC),
                dynamicBadge,
                Icons.Outlined.LocalDrink,
                "VJ DAIRY"
            )
        }
        // TONED MILK (Blue)
        nameLower.contains("toned") || product.id.contains("TM") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF0284C7), Color(0xFF0369A1))),
                Color(0xFFE0F2FE),
                dynamicBadge,
                Icons.Outlined.LocalDrink,
                "VJ DAIRY"
            )
        }
        // BUTTERMILK (Check BEFORE Butter!)
        catLower.contains("buttermilk") || nameLower.contains("butter milk") || product.id.contains("BML") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF14B8A6), Color(0xFF0D9488))),
                Color(0xFFF0FDFA),
                dynamicBadge,
                Icons.Outlined.LocalCafe,
                "VJ DAIRY"
            )
        }
        // CURD (Teal)
        catLower.contains("curd") || nameLower.contains("curd") || product.id.contains("CRD") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF0D9488), Color(0xFF0F766E))),
                Color(0xFFCCFBF1),
                dynamicBadge,
                Icons.Outlined.Kitchen,
                "VJ DAIRY"
            )
        }
        // PANEER (Royal Blue)
        catLower.contains("paneer") || nameLower.contains("paneer") || product.id.contains("PNR") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF2563EB), Color(0xFF1D4ED8))),
                Color(0xFFDBEAFE),
                dynamicBadge,
                Icons.Outlined.GridView,
                "VJ DAIRY"
            )
        }
        // GHEE
        catLower.contains("ghee") || nameLower.contains("ghee") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFFD97706), Color(0xFFB45309))),
                Color(0xFFFEF3C7),
                dynamicBadge,
                Icons.Outlined.Layers,
                "VJ DAIRY"
            )
        }
        // BUTTER
        catLower.contains("butter") || nameLower.contains("butter") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFFCA8A04), Color(0xFFA16207))),
                Color(0xFFFEF9C3),
                dynamicBadge,
                Icons.Outlined.Layers,
                "VJ DAIRY"
            )
        }
        // MILK fallback
        catLower.contains("milk") || nameLower.contains("milk") -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF1D4ED8), Color(0xFF1E3A8A))),
                Color(0xFFDBEAFE),
                dynamicBadge,
                Icons.Outlined.LocalDrink,
                "VJ DAIRY"
            )
        }
        else -> {
            Tuplet(
                Brush.verticalGradient(listOf(Color(0xFF1D5B37), Color(0xFF16472B))),
                Color(0xFFE8F1EC),
                dynamicBadge,
                Icons.Outlined.Inventory2,
                "VJ DAIRY"
            )
        }
    }

    Surface(
        modifier = modifier
            .size(size)
            .border(1.dp, PureWhite.copy(alpha = 0.7f), RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        shadowElevation = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(backgroundBrush)
                .padding(4.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                // Brand Header Tag
                Surface(
                    color = PureWhite.copy(alpha = 0.95f),
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    Text(
                        text = brandName,
                        fontSize = (size.value * 0.11f).sp,
                        fontWeight = FontWeight.Black,
                        color = PrimaryInk,
                        letterSpacing = 1.sp,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                    )
                }

                // Center Icon illustration
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(size * 0.36f)
                        .background(PureWhite.copy(alpha = 0.22f), CircleShape)
                ) {
                    Icon(
                        imageVector = categoryIcon,
                        contentDescription = product.name,
                        tint = PureWhite,
                        modifier = Modifier.size(size * 0.22f)
                    )
                }

                // Bottom Pack Size & Specification Pill
                Surface(
                    color = accentColor,
                    shape = RoundedCornerShape(4.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp)
                ) {
                    Text(
                        text = badgeText,
                        fontSize = (size.value * 0.09f).sp,
                        fontWeight = FontWeight.Bold,
                        color = PrimaryInk,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        }
    }
}

private data class Tuplet(
    val brush: Brush,
    val accentColor: Color,
    val badgeText: String,
    val icon: ImageVector,
    val brand: String
)
