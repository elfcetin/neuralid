"""Paragraf testi için aday metinler (bu proje için yazıldı, alıntı değil) ve karşılaştırma metinleri.

Karşılaştırma metinleri uzak geçiş gözetmeden yazılmış sıradan Türkçe paragraflardır (günlük anlatım,
haber, hava durumu); adaylarla aynı uzunlukta.
"""

BASELINES = {
    "sıradan: günlük": (
        "Sabah erkenden kalkıp pencereyi açtım ve serin havayı içeri aldım. Kahvaltıda peynir, zeytin ve "
        "taze ekmek vardı. Sonra kısa bir yürüyüşe çıktım; sokaklar henüz sessizdi ve fırının önünde birkaç "
        "kişi bekliyordu. Eve döndüğümde kitabımın kaldığım sayfasını açtım ve öğlene kadar okudum. Akşam "
        "yine dışarı çıkmayı düşünüyorum."
    ),
    "sıradan: haber": (
        "Şehrin yeni kütüphanesi geçen ay hizmete açıldı. Binada çalışma salonları, çocuklar için bir okuma "
        "köşesi ve küçük bir kafe bulunuyor. Yetkililer kütüphanenin hafta sonları da açık olacağını, "
        "üyeliğin ise ücretsiz olduğunu belirtti. İlk haftada binlerce kişi kütüphaneyi ziyaret etti ve pek "
        "çok kitap ödünç alındı."
    ),
    "sıradan: hava": (
        "Bugün hava parçalı bulutlu olacak, öğleden sonra bazı bölgelerde kısa süreli sağanak yağış "
        "bekleniyor. Rüzgarın kuzeyden orta kuvvette esmesi, sıcaklığın ise mevsim normallerinin biraz "
        "altında seyretmesi tahmin ediliyor. Hafta sonuna doğru havanın ısınması ve yağışların azalması "
        "öngörülüyor. Sürücülerin dikkatli olması öneriliyor."
    ),
}

CANDIDATES = {
    "1: şair (öneri)": (
        "sisli bir akşam eski kalenin ahşap iskelesinde ak sakallı bir şair kalemini eline alır. kedisi "
        "sıcak taşta uyuklarken o kelime kelime eşsiz bir şiir yazar. aşağıda sokak lambası yanar, hafif "
        "bir yel asma yapraklarını sallar. şehirden gelen bir gezgin selam verip yanına oturur ve ikisi gece "
        "yarısına dek sessizce denizi seyreder."
    ),
    "2: ressam": (
        "kış akşamı sisli sahilde eski bir atölye vardır. içeride yaşlı bir ressam sedef kakmalı kalemle "
        "kelebek desenleri çizer, kedisi sıcak sobanın yanında uyuklar. pencereden kale surları ve ahşap "
        "iskele görünür. ressam her akşam kısa bir şiir yazar, sonra lambayı söndürüp sessiz sokakta "
        "yavaşça yürür."
    ),
    "3: balıkçı": (
        "sisli bir kış akşamı eski kalede ilk ışık yanar. ahşap iskelede yaşlı bir balıkçı sessizce halat "
        "sarar, kedisi sıcak taşa yaslanıp uyuklar. kale kapısında kelebek desenli eski bir kilim asılıdır. "
        "şehirden gelen bir gezgin kadim surları keşfetmek isteyince dik yokuşu ağır ağır aşar. gece "
        "ilerledikçe sahil derin bir sessizliğe bürünür."
    ),
    "4: göl": (
        "kasım akşamında kızıl yapraklar ıslak kaldırımlara süzülürken kıyıdaki salkım söğütler sakin "
        "gölün üstüne eğilir. uzakta bir kaplumbağa yosunlu taşların arasından ağır ağır yüzer, çakıllı "
        "patikada kuşlar ılık güneşe doğru kanat çırpar. akşamüstü sis alçalır ve ışıklar tek tek yanınca "
        "sahil sessiz bir aynaya dönüşür."
    ),
}


# Seçilen metin (2026-12-19): backend'deki paragraf testi bunu kullanır (V10 migration'ı ve
# ParagraphFeatureExtractor.TEXT). Değişirse ikisi de değişmeli; testler aynılığı denetler.
CHOSEN = "3: balıkçı"
