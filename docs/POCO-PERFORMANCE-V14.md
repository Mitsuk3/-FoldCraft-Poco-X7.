# V0.14 — Fold Craft Poco X7

- Forge 1.15.2 em Poco X7: RAM automática limitada a 4 GiB e reserva de 1280 MiB quando possível (piso de orçamento de 1536 MiB, sem aumentar a alocação anterior). Configuração manual e flags JVM explícitas preservadas.
- Perfil JoJo e Carregamento prioritário habilitam processamento de terreno em thread separada apenas no Forge, quando a opção original existe. Mantém perfil adaptativo e proteção térmica; não modifica estruturas nem geração de chunks do servidor.
- Inicialização: elimina seleção de Java duplicada no modo automático e tarefa de compatibilidade exclusiva de Forge anterior a 1.6. Não pula verificação de dependências ou reparos necessários.
- Criar host: formulário rolável com botão de ação fixo do diálogo, não fecha em caso de dados inválidos. Valida código de cinco dígitos e credencial retornados, exibe expiração retornada pelo serviço; mantém aprovação dos convidados e transporte Terracotta.
- Cloudflare: TTL renovável P2P em espera 12 h, publicado 24 h; dedicado em espera 72 h, publicado 14 dias. Dados e namespace preservados; salas expiradas não ressuscitam. P2P exige host ativo.
- Atualizador verifica SHA-256 do asset publicado, package e assinatura; evita diálogos duplicados; falhas de rede não interrompem abertura. Publicação ARM64 usa notas da versão correspondente.
- Pendente: medir FPS/RAM/TPS/tempo de inicialização; validar hotbar, Forge e JoJo, conexão P2P em dispositivos distintos, instalação e atualização in-app. O JAR do mod não foi alterado. A chave de debug existente não é adequada para uma distribuição pública de produção; migração de assinatura exigirá planejamento para não perder dados.
