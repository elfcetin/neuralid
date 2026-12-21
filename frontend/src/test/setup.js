// Testler Türkçe metinlerle yazıldı: jsdom'un tarayıcı dili en-US, Türkçe yapılır (arayüz dili algılaması
// tarayıcı diline bakar; bkz. i18n/language.jsx). İngilizce testler dili açıkça seçer.
if (typeof navigator !== 'undefined') {
  Object.defineProperty(navigator, 'languages', { value: ['tr-TR', 'tr'], configurable: true });
  Object.defineProperty(navigator, 'language', { value: 'tr-TR', configurable: true });
}
