package neuralid.backend.db;

public enum BankMode {
    // Veri toplama: kararlar yalnızca kaydedilir. Profiller yalnızca bu moddaki oturumlardan kurulur.
    COLLECTION,
    // Kararlar uygulanır ve risk bilgisi istemciye döner
    DEMO
}
