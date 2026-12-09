# V0.10 — convite curto e duração de salas

- O código curto do lobby passa a aparecer e ser copiado também no painel de host dentro do jogo. O código Terracotta continua interno para a conexão; hosts legados sem lobby continuam compatíveis.
- Publicação e heartbeat P2P fazem novas tentativas com backoff limitado após falhas transitórias. Heartbeat saudável a cada 30 segundos. Nenhuma mudança no transporte Terracotta.
- Serviço de lobby: janela renovável de 2 h para espera P2P, 48 h para espera dedicada, 6 h para P2P publicado e 7 dias para servidor dedicado publicado. O servidor Java externo continua necessário; sala não equivale a servidor executando. Alteração de TTL não recupera salas já expiradas.
- Otimizações V0.9 preservadas; métricas no Poco X7, Forge/JoJo, skins em jogo, reconexão e desempenho ainda precisam de validação real.

- Asset scan checks file size even during fast startup, so truncated downloads are repaired without hashing every valid file. Progress checks batched every 64 entries with final completion notification; unique content verification preserved. All explicitly selected performance presets now enable thermal protection, with unknown thermal readings resetting cooldown. No modification to chunk engine or JoJo JAR.
