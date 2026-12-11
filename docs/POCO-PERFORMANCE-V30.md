# Astra Launcher V0.30 — transporte de voz experimental

- Cliente WebSocket TLS e autenticação por credencial individual da sala, tanto host quanto convidado.
- Relay comum para salas P2P e Cloud; não é P2P direto. UDP direto/NAT permanece pendente.
- Áudio Opus encaminhado sem persistência, somente entre membros aprovados com voz habilitada; limites e revogação de acesso.
- Preserva o push-to-talk, filtros, volume e mute existentes. Não registra áudio.
- Código do Worker em server/lobby/lobby.js; requer implantação no Worker existente e testes de autorização antes de ativar em produção.
- Build ARM64 e funcionamento em Android ainda não comprovados.
