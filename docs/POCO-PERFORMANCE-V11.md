# V0.11 — estabilidade e carregamento

- Opt-in via perfil Carregamento prioritário: 30 FPS, escala de 65% com redução em dois passos até 52% (piso 50%; nunca aumenta escala manual inferior). Três janelas baixas de 5 s antes de reduzir; 12 boas antes de subir um passo. Conta frames apresentados pelo TextureView, não FPS do motor; não mede TPS. Ignora menus, amostras inválidas, foco perdido, resolução fixa e superfície destruída. Proteção térmica combinada pelo menor fator, sem multiplicar reduções.
- Perfil reduz raio de 4 para 3 chunks e mipmap 2 para 0; pode reduzir qualidade visual, não acelera diretamente geração no servidor. Forge threaded terrain segue opt-in e depende do arquivo original.
- Corrige flag de superfície destruída ao recriar e evita redimensionar superfície nula/destruída. Perfis anteriores e multiplayer preservados. Testes de política e build ARM64; validação no dispositivo pendente.
