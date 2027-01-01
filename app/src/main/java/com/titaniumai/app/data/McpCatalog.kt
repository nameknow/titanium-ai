package com.titaniumai.app.data

data class McpCatalogEntry(
    val id: String,
    val name: String,
    val endpointUrl: String,
    val authBadge: String,
    val description: String
)

object McpCatalog {
    val entries: List<McpCatalogEntry> = listOf(
        McpCatalogEntry(
            id = "mcp_github",
            name = "GitHub",
            endpointUrl = "https://api.githubcopilot.com/mcp/",
            authBadge = "OAuth / PAT",
            description = "Depoları, kod dosyalarını, issue ve PR süreçlerini okuma ve yönetme."
        ),
        McpCatalogEntry(
            id = "mcp_context7",
            name = "Context7",
            endpointUrl = "https://mcp.context7.com/mcp",
            authBadge = "Anahtarsız",
            description = "Kütüphaneler ve çerçeveler için güncel, sürüme özel dokümantasyon getirme."
        ),
        McpCatalogEntry(
            id = "mcp_deepwiki",
            name = "DeepWiki",
            endpointUrl = "https://mcp.deepwiki.com/mcp",
            authBadge = "Ücretsiz",
            description = "Açık kaynak GitHub repolarının mimarisini ve wiki yapısını sorgulama."
        ),
        McpCatalogEntry(
            id = "mcp_firecrawl",
            name = "Firecrawl",
            endpointUrl = "https://mcp.firecrawl.dev/v2/mcp",
            authBadge = "Ücretsiz / Key",
            description = "Web araması, sayfa kazıma (scrape), belge ayrıştırma ve site tarama."
        ),
        McpCatalogEntry(
            id = "mcp_cloudflare",
            name = "Cloudflare",
            endpointUrl = "https://mcp.cloudflare.com/mcp",
            authBadge = "OAuth / Token",
            description = "Workers, D1, R2, dokümantasyon ve altyapı araçlarına doğrudan erişim."
        ),
        McpCatalogEntry(
            id = "mcp_sentry",
            name = "Sentry",
            endpointUrl = "https://mcp.sentry.dev/mcp",
            authBadge = "OAuth",
            description = "Üretim hatalarını, stack trace kayıtlarını ve kök neden analizini inceleme."
        ),
        McpCatalogEntry(
            id = "mcp_notion",
            name = "Notion",
            endpointUrl = "https://mcp.notion.com/mcp",
            authBadge = "OAuth / Token",
            description = "Notion sayfalarını arama, okuma ve veritabanı sorguları çalıştırma."
        ),
        McpCatalogEntry(
            id = "mcp_linear",
            name = "Linear",
            endpointUrl = "https://mcp.linear.app/mcp",
            authBadge = "OAuth / Key",
            description = "Linear issue, proje, sprint ve yorumlarını listeleme ve güncelleme."
        ),
        McpCatalogEntry(
            id = "mcp_supabase",
            name = "Supabase",
            endpointUrl = "https://mcp.supabase.com/mcp",
            authBadge = "OAuth / Token",
            description = "Postgres veritabanı, Edge Functions, loglar ve depolama yönetimi."
        ),
        McpCatalogEntry(
            id = "mcp_tavily",
            name = "Tavily",
            endpointUrl = "https://mcp.tavily.com/mcp/",
            authBadge = "Anahtarsız / Key",
            description = "Gerçek zamanlı web araması, içerik çıkarımı ve site haritalama."
        ),
        McpCatalogEntry(
            id = "mcp_exa",
            name = "Exa",
            endpointUrl = "https://mcp.exa.ai/mcp",
            authBadge = "Anahtarsız / Key",
            description = "Yapay zeka odaklı anlamsal web araması ve çok adımlı derin araştırma."
        ),
        McpCatalogEntry(
            id = "mcp_canva",
            name = "Canva",
            endpointUrl = "https://mcp.canva.com/mcp",
            authBadge = "OAuth 2.1",
            description = "Canva tasarımlarını arama, oluşturma, düzenleme ve dışa aktarma."
        ),
        McpCatalogEntry(
            id = "mcp_stripe",
            name = "Stripe",
            endpointUrl = "https://mcp.stripe.com",
            authBadge = "OAuth / Key",
            description = "Stripe müşteri, ürün, fiyat, ödeme bağlantısı ve abonelik araçları."
        )
    )
}

object DefaultSkillsCatalog {
    val presets: List<SkillItem> = listOf(
        SkillItem(
            id = "skill_first_principles",
            name = "İlk İlkeler & Sıfırdan Fikir",
            instruction = "Bir fikri sıfırdan üretirken mevcut kalıpları kopyalama; problemi temel gerçeklere indirge, kısıtları ve kaldıraç noktalarını çıkar, somut mimari ve uygulanabilir yol haritası sun.",
            enabled = false
        ),
        SkillItem(
            id = "skill_critical_premortem",
            name = "Eleştirel Analiz & Olasılık",
            instruction = "Övgü yapma. Fikri veya planı Pre-Mortem yöntemiyle test et: en olası 3 başarısızlık senaryosunu, gerçekleşme olasılığı aralığını, kör noktaları ve kararı tersine çevirecek eşikleri açıkça belirt.",
            enabled = false
        ),
        SkillItem(
            id = "skill_github_critique",
            name = "GitHub Repo Mühendislik Eleştirisi",
            instruction = "İncelenen GitHub reposunda dosya yapısı, bağımlılık şişkinliği, güvenlik/hata yönetimi, performans darboğazları ve okunabilirlik açıklarını somut dosya adlarıyla eleştir ve öncelikli düzeltme planı ver.",
            enabled = false
        ),
        SkillItem(
            id = "skill_deep_research",
            name = "Derin Araştırma Sentezi",
            instruction = "Çok açılı karşılaştırma yaparken yalnızca yüzeysel özet verme; birim ekonomi, gizli kısıtlar, gerçek saha tuzakları ve karar matrisini doğrulanmış verilerle sentezle.",
            enabled = false
        ),
        SkillItem(
            id = "skill_concise",
            name = "Net ve Doğrudan",
            instruction = "Gereksiz giriş cümlesi ve dolgu kullanmadan doğrudan sonuca odaklan.",
            enabled = false
        ),
        SkillItem(
            id = "skill_code",
            name = "Temiz Kod",
            instruction = "Kod örneklerini eksiksiz, modern, modüler ve gereksiz soyutlamadan arındırılmış yaz.",
            enabled = false
        )
    )
}
