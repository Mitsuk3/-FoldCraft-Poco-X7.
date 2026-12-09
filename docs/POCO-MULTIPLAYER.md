# Multijogador Poco X7
- Tradução PT-BR das strings Terracotta e de controles/lançamento selecionadas. Outras telas ainda podem usar inglês.
- Host e código usam o fluxo LAN/P2P existente; IP usa os argumentos de servidor nativos.
- Exportação Forge: Minecraft/Forge exatos a partir da versão instalada, JARs ativos no diretório mods (somente nível raiz), sem mundos e credenciais. Importação usa o instalador existente. O compartilhamento depende de autorização de redistribuição. Não exporta configs, dependências de mods fora da pasta ou outros loaders.
- Convite FC1 inclui código Terracotta e link HTTPS de um pacote previamente publicado pelo anfitrião; não carrega credenciais. Convidado confirma antes de importar. O upload na Cloudflare e a sincronização automática após conexão permanecem pendentes.
- A hospedagem em nuvem não foi ativada; o host LAN executa no dispositivo anfitrião.

- O convite FC1 inicia o download pelo instalador nativo após confirmação, sem instalação automática. O painel experimental de host na nuvem usa as rotas do Worker e do controlador Rust (status, start, stop) com autenticação HTTPS, mas requer origem já provisionada e não publica nem aloca máquinas.
