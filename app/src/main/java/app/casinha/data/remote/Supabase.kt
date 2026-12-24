package app.casinha.data.remote

import app.casinha.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Cliente único do Supabase. Usa só a chave PUBLICÁVEL: quem protege os dados é a RLS
 * no banco, nunca o app.
 */
object Supa {
    val configured: Boolean = BuildConfig.SUPABASE_URL.isNotBlank() && BuildConfig.SUPABASE_KEY.isNotBlank()

    val client: SupabaseClient by lazy {
        createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_KEY) {
            install(Auth)
            install(Postgrest)
            install(Realtime)
        }
    }
}

@Serializable
data class HouseRow(
    val id: String,
    val name: String,
    val emoji: String = "🏠",
)

@Serializable
data class MemberRow(
    @SerialName("house_id") val houseId: String,
    @SerialName("user_id") val userId: String,
    val role: String = "member",
)

@Serializable
data class ProfileRow(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_color") val avatarColor: String? = null,
)

@Serializable
data class ShoppingItemRow(
    val id: String,
    @SerialName("house_id") val houseId: String,
    val name: String,
    @SerialName("quantity_label") val quantityLabel: String? = null,
    val status: String = "pending",
    @SerialName("price_cents") val priceCents: Int? = null,
    @SerialName("added_by") val addedBy: String? = null,
    @SerialName("picked_by") val pickedBy: String? = null,
    @SerialName("purchase_id") val purchaseId: String? = null,
    /** Grupo de compras a que o item pertence; nulo = item solto na lista. */
    @SerialName("group_id") val groupId: String? = null,
    @SerialName("created_at") val createdAt: String = "",
) {
    val inCart: Boolean get() = status == "in_cart"
}

/** Grupo de itens na lista (ex.: uma receita). O banco o apaga quando tudo dele é comprado. */
@Serializable
data class ShoppingGroupRow(
    val id: String,
    @SerialName("house_id") val houseId: String,
    val name: String,
    @SerialName("created_by") val createdBy: String? = null,
    @SerialName("created_at") val createdAt: String = "",
)

@Serializable
data class PriceRow(
    @SerialName("name_key") val nameKey: String,
    @SerialName("last_price_cents") val lastPriceCents: Int,
)

@Serializable
data class PurchaseRow(
    val id: String,
    @SerialName("total_cents") val totalCents: Int,
    @SerialName("item_count") val itemCount: Int,
    @SerialName("paid_by") val paidBy: String? = null,
    @SerialName("finalized_at") val finalizedAt: String = "",
)
