# Astra Voice V1.1 — chat de voz do host (planejado)

Este documento registra requisitos, não uma implementação.

- Chat de voz independente de STT/TTS, para participantes convidados da mesma sala do launcher (P2P e Cloud), sem depender de mod Minecraft.
- Desativado por padrão. Cada participante habilita explicitamente o recurso e concede RECORD_AUDIO. Push-to-talk com botão touch separado e tecla configurável; não manter microfone ativo quando solto, em pausa ou fora da sala.
- Integrar com o transporte e autenticação de sessão já existentes. O código de cinco dígitos é para descoberta da sala, não uma chave criptográfica; usar credenciais de sessão imprevisíveis e proteção de transporte. Não expor endereços ou áudio publicamente; não aceitar áudio de participantes não autorizados.
- Propor Opus mono, frames de 20 ms, bitrate adaptativo, buffer de jitter limitado, supressão de eco quando disponível, controle de volume por participante, mute, indicador de fala, bloqueio e saída imediata. Sem gravação, sem histórico de áudio, sem escuta permanente.
- Arbitragem de microfone com Astra Voice STT: nunca capturar simultaneamente, avisar usuário quando ocupado. Não reproduzir a própria captura. Não misturar fluxo de voz com pacotes do jogo sem isolamento e limites.
- Host Cloud persistente quando aplicável: áudio funciona entre participantes remanescentes autorizados; verificar o transporte real do host, sem inventar suporte.
- Validar em dois aparelhos ARM64 em rede local, rede móvel e Cloud; medir latência, perda, FPS, RAM, bateria, reconexão, permissões, mute e cancelamento. Preservar todos os recursos anteriores.
- Entrega: APK ARM64 compilado e assinado; distinguir build de validação real. Prioridade inicial: resolver build V1.0.
