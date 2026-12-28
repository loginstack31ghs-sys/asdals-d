# SeaSMP 1.0.0 (Spigot 1.21.11)

## Derleme
`mvn package` -> `target/SeaSMP-1.0.0.jar`  (Java 21)
Bilgisayarın yoksa: projeyi GitHub'a yükle, Actions > build > artifact'ten jar indir.

## Kurulum
1. Jar'ı plugins/ içine at (Multiverse-Core ile).
2. İlk açılışta lobi (yoksa), kaptan1, kaptan2 demo dünyaları oluşur.
3. server.properties: player-idle-timeout=0 (AFK atılmasın).
4. Lobide `/smp npc` ile Kaptan'ı yerleştir.
5. `dist/SeaSMP-pack.zip` dosyasını doğrudan indirme linki veren bir yere koy,
   url ve sha1'i config.yml'ye yaz.
6. Admin: `/smp event start|stop`, `/smp coin <oyuncu> <miktar>`, `/smp reload`

## Durum
Kaynak kod, 1.21.11 API kaynaklarına (Paper dalı) karşı tip kontrolünden geçti.
Spigot jar'ı ile Maven derlemesi ve sunucuda oyun testi YAPILMADI.
