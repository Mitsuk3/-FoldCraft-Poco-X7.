# V0.12 — precisão da hotbar e estabilidade de FPS

- Projeta área de toque usando framebuffer, escala GUI e dimensões físicas do TextureView, com atualização na mudança de resolução. Preserva ajuste manual.
- Fixa ID do dedo; evita seleção por outro dedo, repetição de slot e coordenadas fora da área.
- Perfil Mais FPS passa a usar adaptação opt-in; duas amostras graves (<15 FPS) ativam nível emergencial de redução relativa até 30%, piso 45%. Mantém proteção térmica e recuperação lenta.
- Evita eventos redundantes de redimensionamento quando framebuffer não muda.
- Preserva multiplayer, opções de chunks, mod, mundos e controles. Novo código de sala permanece pendente. Testes isolados; FPS e hotbar JoJo exigem validação real.
