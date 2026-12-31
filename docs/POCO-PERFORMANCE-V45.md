# Astra Launcher V0.45 — mods da sala mais rápidos

- "Disponibilizar" (anfitrião) agora envia 4 partes do pacote ao mesmo tempo, em vez de uma por vez. Cada parte que falha por rede é repetida até 4 vezes, sem perder o envio inteiro.
- Os mods entram no pacote sem recompressão (JARs já são comprimidos), o que poupa CPU do celular do anfitrião. O SHA-256 do pacote é calculado enquanto ele é gravado, sem uma leitura extra.
- Se o pacote que já está na sala tem exatamente os mesmos mods, o anfitrião não envia nada de novo.
- O convidado baixa 4 partes ao mesmo tempo, com repetição em falhas de rede.
- Com pacotes de anfitriões na 0.45 ou mais nova, o convidado baixa só as partes dos mods que faltam ou mudaram. Cada mod é conferido pelo SHA-256 do manifesto antes de entrar na pasta mods. Se faltar quase tudo, ou o pacote vier de um anfitrião com versão antiga, baixa o pacote inteiro e confere o ZIP como antes.
- Compatível nos dois sentidos com a 0.44: o serviço da sala não mudou, e o pacote novo continua sendo um ZIP válido para versões antigas.
- Testes: PocoPackRangesTest (fora do Android) e um teste local do ZIP sem recompressão, dos deslocamentos e da instalação parcial. Não foi testado entre dois celulares reais; a velocidade depende da rede e do serviço da sala.
- Version code 1384.
