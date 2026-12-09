# V0.15 — sincronização do anfitrião (primeira etapa)

- Servidor dedicado com pacote previamente publicado no serviço Fold: procura uma versão instalada com Minecraft 1.15.2, Forge exato e todos os JARs conferidos por SHA-256. Reutiliza a versão compatível após confirmação.
- Se não houver instalação compatível, uma confirmação inicia download, validação do ZIP, instalação em nova instância e tentativa de conexão. A versão anterior e mundos ficam intactos.
- Validação restrita a manifest.json e overrides/mods/*.jar, com verificação de tamanho, hash, nomes, ausência de caminhos extras e conferência da instalação antes da conexão. Não instala arquivos arbitrários, configurações, mundos ou credenciais.
- Não é permitido instalar mods silenciosamente: o convidado confirma o download e deve confiar no anfitrião.
- Limites: o servidor precisa publicar um pacote compatível previamente; transferência automática P2P, upload do anfitrião, outros formatos/versões e teste real entre dois dispositivos ainda não implementados. Preserva recursos e pendências anteriores.
