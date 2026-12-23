-- algo-v2 Parça C: kritik anomali katmanının sonucu (robust z, bağımsız anomali sayıları, kurallar, gölge karar).
-- Eski kararlarda NULL. neuralbank.risk.critical.enforce=false iken risk_score/action bu sonuca göre değişmez.
ALTER TABLE risk_assessment ADD COLUMN critical jsonb;
