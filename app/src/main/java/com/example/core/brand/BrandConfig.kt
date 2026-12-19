package com.example.core.brand

/**
 * Centrally configurable MindSparQ Education and Technology brand identity,
 * digital channels, and voluntary development support configuration.
 */
enum class PaymentConfigStatus(val badge: String) {
    CONFIGURATION_PENDING("CONFIGURATION_PENDING"),
    ACTIVE("ACTIVE")
}

data class SocialChannel(
    val id: String,
    val label: String,
    val subtitle: String,
    val url: String
)

data class SupportPaymentMethod(
    val id: String,
    val name: String,
    val subtitle: String,
    val status: PaymentConfigStatus = PaymentConfigStatus.CONFIGURATION_PENDING,
    val detailNote: String
)

data class BrandProfile(
    val appName: String = "MindSparQ Office",
    val organizationName: String = "MindSparQ Education and Technology",
    val tagline: String = "Empowering Minds · Inspiring Innovation",
    val aboutDescription: String = "MindSparQ is an education and technology organization focused on innovative education, digital learning, skill development and technology-driven solutions.",
    val founderAndCeo: String = "Samay Budhathoki Chhetri",
    val headOffice: String = "Butwal-11, Kalikanagar, Rupandehi, Nepal",
    val mission: String = "Empowering minds through education, technology and innovation.",
    val vision: String = "Building a future-ready learning and technology ecosystem.",
    val footerNotice: String = "Made by MindSparQ Education and Technology · Nepal",
    val whatsappNumberDisplay: String = "+977 9857058666",
    val channels: List<SocialChannel> = listOf(
        SocialChannel(
            id = "website",
            label = "Official Website",
            subtitle = "mindsparqeducation.com.np",
            url = "https://mindsparqeducation.com.np"
        ),
        SocialChannel(
            id = "facebook",
            label = "Official Facebook",
            subtitle = "MindSparQ Education and Technology",
            url = "https://www.facebook.com/MindSparQEducationAndTechnology"
        ),
        SocialChannel(
            id = "linkedin",
            label = "LinkedIn",
            subtitle = "merokhoj56",
            url = "https://np.linkedin.com/in/merokhoj56"
        ),
        SocialChannel(
            id = "whatsapp",
            label = "WhatsApp Support",
            subtitle = "+977 9857058666",
            url = "https://wa.me/9779857058666"
        )
    ),
    val paymentMethods: List<SupportPaymentMethod> = listOf(
        SupportPaymentMethod(
            id = "esewa",
            name = "eSewa",
            subtitle = "Official merchant API · Server-verified",
            status = PaymentConfigStatus.CONFIGURATION_PENDING,
            detailNote = "Awaiting production merchant credentials & backend transaction verification."
        ),
        SupportPaymentMethod(
            id = "khalti",
            name = "Khalti",
            subtitle = "Official merchant API · Server-verified",
            status = PaymentConfigStatus.CONFIGURATION_PENDING,
            detailNote = "Awaiting production merchant credentials & backend transaction verification."
        ),
        SupportPaymentMethod(
            id = "bank_transfer",
            name = "Bank Transfer",
            subtitle = "Verified institutional bank account",
            status = PaymentConfigStatus.CONFIGURATION_PENDING,
            detailNote = "Verified MindSparQ Education and Technology bank details pending configuration."
        ),
        SupportPaymentMethod(
            id = "merchant_qr",
            name = "Merchant QR",
            subtitle = "Verified Fonepay / NepalPay QR",
            status = PaymentConfigStatus.CONFIGURATION_PENDING,
            detailNote = "Verified merchant QR image pending admin dashboard publication."
        )
    )
)

object BrandConfig {
    val current: BrandProfile = BrandProfile()
}
