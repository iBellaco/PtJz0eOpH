package com.example.data

/**
 * Product identifiers shared by the client UI and the trusted economy service.
 * The amount is authoritative only on the server; it is kept here to render
 * the same catalogue before Google Play returns localized product details.
 */
data class EssenceProduct(
    val productId: String,
    val currency: EssenceCurrency,
    val amount: Long,
    val label: String,
    val displayPrice: String
)

object EssenceProductCatalog {
    val blue: List<EssenceProduct> = listOf(
        EssenceProduct("essence_blue_10", EssenceCurrency.BLUE, 10, "10 EA", "$1.00 USD"),
        EssenceProduct("essence_blue_20", EssenceCurrency.BLUE, 20, "20 EA", "$2.00 USD"),
        EssenceProduct("essence_blue_30", EssenceCurrency.BLUE, 30, "30 EA", "$3.00 USD"),
        EssenceProduct("essence_blue_40", EssenceCurrency.BLUE, 40, "40 EA", "$4.00 USD"),
        EssenceProduct("essence_blue_50", EssenceCurrency.BLUE, 50, "50 EA", "$5.00 USD"),
        EssenceProduct("essence_blue_60", EssenceCurrency.BLUE, 60, "60 EA", "$6.00 USD"),
        EssenceProduct("essence_blue_70", EssenceCurrency.BLUE, 70, "70 EA", "$7.00 USD"),
        EssenceProduct("essence_blue_80", EssenceCurrency.BLUE, 80, "80 EA", "$8.00 USD"),
        EssenceProduct("essence_blue_90", EssenceCurrency.BLUE, 90, "90 EA", "$9.00 USD"),
        EssenceProduct("essence_blue_100", EssenceCurrency.BLUE, 100, "100 EA", "$10.00 USD"),
        EssenceProduct("essence_blue_250", EssenceCurrency.BLUE, 250, "250 EA", "$25.00 USD"),
        EssenceProduct("essence_blue_500", EssenceCurrency.BLUE, 500, "500 EA", "$50.00 USD"),
        EssenceProduct("essence_blue_1000", EssenceCurrency.BLUE, 1_000, "1,000 EA", "$100.00 USD")
    )

    val orange: List<EssenceProduct> = listOf(
        EssenceProduct("essence_orange_1", EssenceCurrency.ORANGE, 1, "1 EN", "$1.00 USD"),
        EssenceProduct("essence_orange_5", EssenceCurrency.ORANGE, 5, "5 EN", "$5.00 USD"),
        EssenceProduct("essence_orange_10", EssenceCurrency.ORANGE, 10, "10 EN", "$10.00 USD"),
        EssenceProduct("essence_orange_25", EssenceCurrency.ORANGE, 25, "25 EN", "$25.00 USD"),
        EssenceProduct("essence_orange_50", EssenceCurrency.ORANGE, 50, "50 EN", "$50.00 USD"),
        EssenceProduct("essence_orange_100", EssenceCurrency.ORANGE, 100, "100 EN", "$100.00 USD")
    )

    val all: List<EssenceProduct> = blue + orange
}
