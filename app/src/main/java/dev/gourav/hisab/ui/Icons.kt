package dev.gourav.hisab.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.DirectionsBike
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.*
import androidx.compose.ui.graphics.vector.ImageVector

/** Icons people can pick for their own categories. The key is what gets saved. */
val iconSet: Map<String, ImageVector> = linkedMapOf(
    "basket" to Icons.Outlined.ShoppingBasket, "restaurant" to Icons.Outlined.Restaurant, "coffee" to Icons.Outlined.LocalCafe, "bus" to Icons.Outlined.DirectionsBus,
    "car" to Icons.Outlined.DirectionsCar, "bike" to Icons.AutoMirrored.Outlined.DirectionsBike, "fuel" to Icons.Outlined.LocalGasStation, "bag" to Icons.Outlined.ShoppingBag,
    "home" to Icons.Outlined.Home, "bolt" to Icons.Outlined.Bolt, "water" to Icons.Outlined.WaterDrop, "wifi" to Icons.Outlined.Wifi, "phone" to Icons.Outlined.Smartphone,
    "repeat" to Icons.Outlined.Autorenew, "health" to Icons.Outlined.FavoriteBorder, "medical" to Icons.Outlined.MedicalServices, "gym" to Icons.Outlined.FitnessCenter, "movie" to Icons.Outlined.Movie,
    "music" to Icons.Outlined.MusicNote, "game" to Icons.Outlined.SportsEsports, "sport" to Icons.Outlined.SportsCricket, "flight" to Icons.Outlined.FlightTakeoff, "hotel" to Icons.Outlined.Hotel,
    "school" to Icons.Outlined.School, "book" to Icons.AutoMirrored.Outlined.MenuBook, "cash" to Icons.Outlined.Payments, "growth" to Icons.AutoMirrored.Outlined.TrendingUp, "savings" to Icons.Outlined.Savings,
    "bank" to Icons.Outlined.AccountBalance, "receipt" to Icons.AutoMirrored.Outlined.ReceiptLong, "work" to Icons.Outlined.WorkOutline, "wallet" to Icons.Outlined.AccountBalanceWallet, "card" to Icons.Outlined.CreditCard,
    "undo" to Icons.AutoMirrored.Outlined.Undo, "gift" to Icons.Outlined.CardGiftcard, "family" to Icons.Outlined.FamilyRestroom, "child" to Icons.Outlined.ChildCare, "pet" to Icons.Outlined.Pets,
    "plant" to Icons.Outlined.LocalFlorist, "clothes" to Icons.Outlined.Checkroom, "beauty" to Icons.Outlined.ContentCut, "tools" to Icons.Outlined.Handyman, "computer" to Icons.Outlined.Computer,
    "temple" to Icons.Outlined.TempleHindu, "donate" to Icons.Outlined.VolunteerActivism, "festival" to Icons.Outlined.Celebration, "star" to Icons.Outlined.StarOutline, "dots" to Icons.Outlined.MoreHoriz,
)

fun iconOf(key: String?): ImageVector = iconSet[key] ?: Icons.Outlined.MoreHoriz
