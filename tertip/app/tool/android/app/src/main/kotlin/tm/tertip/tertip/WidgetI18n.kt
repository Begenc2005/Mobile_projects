package tm.tertip.tertip

object WidgetI18n {
    private val tr = mapOf(
        "pickHabit" to "Bir alışkanlık seç",
        "title" to "Widget ayarları", "subtitle" to "Görünümü telefonuna göre özelleştir",
        "style" to "Stil", "theme" to "Tema", "system" to "Sistem", "light" to "Açık", "dark" to "Koyu",
        "opacity" to "Arka plan opaklığı", "accent" to "Vurgu rengi",
        "header" to "Başlık ve ilerleme", "hideDone" to "Tamamlananları gizle",
        "habitColors" to "Alışkanlık renklerini kullan", "save" to "Kaydet",
        "tertip" to "Tertip", "samsung" to "Samsung One UI", "xiaomi" to "Xiaomi HyperOS",
        "tertipDesc" to "Uygulamanın görünümü", "samsungDesc" to "One UI widget stili", "xiaomiDesc" to "HyperOS widget stili",
        "hint" to "Widget'taki daireye dokunarak alışkanlıkları uygulamayı açmadan tamamlayabilirsin.",
    )
    private val tk = mapOf(
        "pickHabit" to "Endäp saýla",
        "title" to "Widjet sazlamalary", "subtitle" to "Görnüşini telefonyňa görä sazla",
        "style" to "Stil", "theme" to "Tema", "system" to "Ulgam", "light" to "Ýagty", "dark" to "Garaňky",
        "opacity" to "Fonuň aýdyňlygy", "accent" to "Esasy reňk",
        "header" to "Sözbaşy we ösüş", "hideDone" to "Ýerine ýetirilenleri gizle",
        "habitColors" to "Endäp reňklerini ulan", "save" to "Ýatda sakla",
        "tertip" to "Tertip", "samsung" to "Samsung One UI", "xiaomi" to "Xiaomi HyperOS",
        "tertipDesc" to "Programmanyň görnüşi", "samsungDesc" to "One UI widjet stili", "xiaomiDesc" to "HyperOS widjet stili",
        "hint" to "Widjetdäki tegelege basyp, endäpleri programmany açman tamamlap bilersiň.",
    )
    private val ru = mapOf(
        "pickHabit" to "Выберите привычку",
        "title" to "Настройки виджета", "subtitle" to "Сделайте его родным для вашего телефона",
        "style" to "Стиль", "theme" to "Тема", "system" to "Система", "light" to "Светлая", "dark" to "Тёмная",
        "opacity" to "Непрозрачность фона", "accent" to "Акцентный цвет",
        "header" to "Заголовок и прогресс", "hideDone" to "Скрывать выполненные",
        "habitColors" to "Цвета привычек", "save" to "Сохранить",
        "tertip" to "Tertip", "samsung" to "Samsung One UI", "xiaomi" to "Xiaomi HyperOS",
        "tertipDesc" to "Фирменный стиль приложения", "samsungDesc" to "Стиль виджетов One UI", "xiaomiDesc" to "Стиль виджетов HyperOS",
        "hint" to "Нажмите на кружок привычки, чтобы отметить её прямо с главного экрана.",
    )
    private val en = mapOf(
        "pickHabit" to "Choose a habit",
        "title" to "Widget settings", "subtitle" to "Make it look native on your phone",
        "style" to "Style", "theme" to "Theme", "system" to "System", "light" to "Light", "dark" to "Dark",
        "opacity" to "Background opacity", "accent" to "Accent color",
        "header" to "Header & progress", "hideDone" to "Hide completed habits",
        "habitColors" to "Use habit colors", "save" to "Save",
        "tertip" to "Tertip", "samsung" to "Samsung One UI", "xiaomi" to "Xiaomi HyperOS",
        "tertipDesc" to "The app's own look", "samsungDesc" to "One UI widget style", "xiaomiDesc" to "HyperOS widget style",
        "hint" to "Tap the circle on a habit to complete it right from your home screen.",
    )

    fun t(lang: String, key: String): String = when (lang) {
        "tr" -> tr[key]
        "tk" -> tk[key]
        "ru" -> ru[key]
        else -> null
    } ?: en[key] ?: key
}
