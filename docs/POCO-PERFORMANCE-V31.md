# Astra V0.31 — somente mods

- Sincronização automática após aprovação e publicação do pacote, com consentimento explícito no pedido de entrada.
- Mantém Minecraft, Forge e perfil selecionados: verifica compatibilidade sem baixar ou instalar versões.
- Reutiliza JARs idênticos localmente, confere SHA-256; guarda JARs extras ou divergentes em backup fora da pasta mods, sem tocar em mundos ou configurações.
- P2P e salas Cloud via pacote autorizado do anfitrião. Em Cloud o anfitrião precisa conferir a correspondência com o servidor dedicado. Limite existente: 96 MiB, Forge 1.15.2. Sem download individual por rede nesta revisão.
- Cliente de voz experimental preservado; relay ainda não implantado e APK/Android não validados.
