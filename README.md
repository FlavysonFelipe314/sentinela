<p align="center"><img src="docs/img/icone.svg" width="110" alt="Ícone do Sentinela"></p>
<h1 align="center">Sentinela</h1>
<p align="center">Um guarda com IA para o celular: verifica links, QR codes, mensagens e apps antes que virem golpe.<br>
Android, em português, com a análise feita dentro do aparelho.</p>
<p align="center"><a href="https://flavysonfelipe314.github.io/sentinela/"><b>Conheça a página</b></a> · <a href="https://flavysonfelipe314.github.io/sentinela/#teste"><b>Faça o teste: você cairia?</b></a></p>

![Tela inicial, link de golpe barrado e conversa com a IA](docs/img/capa.webp)

A internet é opcional e vem desligada. Ela tem duas chaves separadas: baixar listas de golpe, que não envia nada da pessoa, e conversar com a IA, que envia a conversa depois de um aceite.

> Este repositório tem só o código. Não há APK pronto para baixar: veja [como rodar](#rodar-pelo-código).

## O que ele faz

| Guarda | Como funciona |
|---|---|
| **Links** | Como navegador padrão, recebe o link tocado em outro app, analisa e só então repassa ao navegador real. Link sem sinais de risco passa sem nenhuma tela. |
| **QR code** | Leitor próprio. Mostra o destino do link ou, em um Pix, o recebedor e o valor, e valida o CRC do código. Também lê QR de imagens compartilhadas. |
| **Mensagens** | Analisa as notificações em memória e avisa quando reconhece táticas de golpe. Dá para colar ou compartilhar um texto. |
| **Assistente** | Com a conversa online ligada, um LLM conversa e investiga o celular com ferramentas que só consultam. Sem ela, responde com guias revisados. Gera relatórios para compartilhar. |
| **Apps escondidos** | Aponta apps de fora da loja sem ícone, disfarçados de sistema ou que enviam muitos dados fora da tela. |
| **Apps conhecidos** | Reconhece 176 apps espiões e de vigilância pelo pacote ou certificado, mesmo com nome e ícone trocados. Avisa quando um app suspeito é instalado. |
| **Código dos apps** | Uma IA lê o APK no próprio aparelho, sem executar nada, e procura código de vírus, mineração, anúncios abusivos e perfil de espião. |
| **Vigilância** | Percebe app escondido que envia dados ou trabalha por horas. A pessoa escolhe: o tempo todo, em horários ou só quando pedir. |
| **Proteção online** | Opcional e desligada de fábrica: baixa a lista de sites de golpe. |
| **Aparelho** | Aponta apps com perfil de trojan bancário (fora da loja + acessibilidade + SMS) e abre a limpeza de espaço do Android. |

Todo alerta explica o motivo em português.

| Verificação de apps | Mensagem suspeita |
|:---:|:---:|
| <img src="docs/img/apps.webp" width="300" alt="Dois apps perigosos encontrados"> | <img src="docs/img/mensagem.webp" width="300" alt="Mensagem de falso parente reconhecida"> |

Os apps perigosos dos prints são [simulados e inofensivos](testes/simulados), feitos para testar o Sentinela.

## Como funciona

```mermaid
flowchart LR
    subgraph C[Celular]
      E[Link, QR, mensagem ou app] --> R[Regras explicáveis]
      E --> N[Modelos de IA locais]
      R --> V[Veredito com o motivo]
      N --> V
      V --> A[Assistente]
      A <--> F[11 ferramentas, só de consulta]
    end
    A <-->|opcional, dados pessoais mascarados| S[servidor/]
    S <--> L[LLM no Ollama Cloud]
```

| Pasta | Responsabilidade |
|---|---|
| [`core`](core) | Kotlin puro: motor de detecção, busca, relatórios e assistente |
| [`app`](app) | Android: Compose, CameraX, ONNX Runtime e leitura de notificações |
| [`servidor`](servidor) | Ponte em Python entre o app e o LLM, com os limites de uso |
| [`ml`](ml) | Treino, avaliação e exportação dos modelos |
| [`bench`](bench) | Avaliação do LLM e de APKs no computador (não vai para o app) |
| [`testes/simulados`](testes/simulados) | Apps inofensivos, um para cada tipo de ameaça |
| [`docs`](docs) | A página do projeto e a medição dos modelos |

### Decisões de projeto

- **Rede neural no aparelho.** O multilingual-e5-small (int8) entende mensagens e perguntas. Cortar o vocabulário para português e inglês reduziu o modelo de 118 para 59 MB, com embeddings idênticos nas 60 frases comparadas.
- **Regras explicáveis.** Cada evidência tem um peso e elas são combinadas por noisy-OR. Se a rede neural falhar, o app segue com as regras.
- **Links sem rede neural:** regressão logística com hashing, para a checagem ser instantânea.
- **Assistente (RAG):** a rede do celular escolhe o guia, que apoia o LLM ou é mostrado inteiro quando não há conversa online. Números de relatório são calculados por código.
- **Paridade treino/produção:** tokenizador, classificadores e modelos em Kotlin são comparados com o Python nos testes.

### Conversa com LLM

```
celular                                servidor/                    Ollama Cloud
guia + análise + fala mascarada  --->  chave, limites, instruções  --->  gemma4
executa a ferramenta pedida      <---  repassa sem guardar         <---  texto ou pedido de ferramenta
filtra e mostra
```

- **O LLM conversa, o celular decide.** O selo "Provável golpe", a análise de apps e os números do relatório vêm do código.
- **11 ferramentas**, todas só de consulta: apps suspeitos, detalhes de um app, instalações recentes, quem lê a tela, envio de dados, estado do aparelho, alertas, proteções, análise de mensagem e de link, e busca nos guias.
- **O servidor não aceita instruções do app**: ele mesmo põe o texto de sistema e só deixa passar as ferramentas conhecidas. Tem limite por aparelho, por IP e de gasto diário. Não registra conversa.
- **Mascaramento no celular:** CPF, telefone, cartão, e-mail, chave Pix, códigos e o caminho dos links são escondidos antes de sair. Nomes não são reconhecidos, e o aceite diz isso.
- **Filtro na volta:** frases com número ou endereço sem fonte, ou conselho perigoso conhecido, são retiradas. Reduz o risco, mas não garante a resposta.
- Se a nuvem falhar, o app avisa e mostra o guia.

**Por que não no aparelho?** As versões 0.3 a 0.7 rodavam o Gemma 4 E2B no celular. Funcionava sem internet, mas ocupava 6 GB e levava cerca de 30 s por resposta com 4 GB de RAM. Na nuvem são cerca de 3 s, em troca de a conversa sair do aparelho. Os testes dos modelos locais estão em [docs/MODELOS.md](docs/MODELOS.md).

### Internet sem abrir mão da privacidade

Até a versão 0.5, a internet ficava em um segundo app e o Android garantia que o Sentinela não enviava nada. Juntar tudo em um APK trocou essa garantia do sistema por uma do código, mais fraca:

- Todo o acesso à rede fica em dois arquivos: `OnlineLink.kt` (lista) e `ChatLink.kt` (conversa), cada um com um endereço fixo e sua chave. Um teste reprova qualquer outro arquivo de `app` ou `core` que use as classes de rede conhecidas. Ele não examina as bibliotecas de terceiros.
- Com as duas chaves desligadas, nada é enviado nem baixado. Desligar a lista apaga o que foi baixado.
- Na versão 0.6, no emulador, o app trafegou 0 bytes com a lista desligada, abrindo a verificação e o assistente. Ligada, recebeu 301 KB e enviou 9 KB, o necessário para pedir a lista.

O que ele baixa é tratado como dado não confiável: site popular nunca é barrado pela lista, que de fato inclui endereços da Amazon e do Mercado Livre.

## Avaliação da IA

Medidos em dados separados do treino. Detalhes e limitações em [docs/MODELOS.md](docs/MODELOS.md).

| Modelo de links (só o domínio, 54.615 exemplos) | |
|---|---|
| ROC-AUC | 0,876 |
| Golpes detectados com 1,1% de falso alarme | 32,8% |

| Motor de mensagens, conjuntos cegos | Golpes detectados | Falsos alarmes |
|---|---|---|
| Só regras e modelo linear (primeiro conjunto) | 3 de 12 | 0 de 12 |
| Com rede neural (mesmo conjunto) | 10 de 12 | 1 de 12 |
| **Com rede neural (conjunto novo, medido uma vez)** | **12 de 12** | **0 de 12** |

| Assistente, 30 perguntas com outras palavras | Guia certo em 1º | Guia certo exibido |
|---|---|---|
| Busca por palavras (BM25) | 4 | 4 |
| Com rede neural | 20 | 25 |

Os conjuntos são pequenos e escritos por quem fez o sistema. Mostram que a rede ajudou, mas não estimam o acerto no mundo real.

### O vazamento na base de dados

Na PhiUSIIL, todo site legítimo tem a forma `https://www.dominio`, sem caminho. A regra "tem essa forma = legítimo" acerta **99,56%** sem IA nenhuma. Um modelo treinado na URL crua decora esse atalho e parece excelente. Por isso o modelo daqui vê apenas o domínio, sem `www`, e nenhum domínio aparece em dois conjuntos.

## Limites de uso do servidor

O servidor existe para a chave da conta nunca ir dentro do app, e para ninguém gastar os créditos de quem o hospeda sem freio.

| Limite | Padrão | Variável |
|---|---:|---|
| Gasto por dia, somando todo mundo | US$ 0,50 | `TETO_USD_DIA` |
| Mensagens por aparelho, por dia | 200 | `PEDIDOS_DIA_APARELHO` |
| Mensagens por endereço IP, por minuto | 30 | `PEDIDOS_MINUTO_IP` |
| Conversas ao mesmo tempo | 3 | `SIMULTANEOS` |
| Tamanho da conversa | 60 mensagens, 40 mil caracteres | fixo no código |
| Tamanho da resposta | 500 tokens | fixo no código |

- Cada consulta que a IA faz ao celular também conta como mensagem.
- O gasto é estimado pelos preços em `USD_ENTRADA` e `USD_SAIDA`, por milhão de tokens. Ao trocar de modelo, ajuste os dois. Pedidos em andamento ainda terminam, então o total pode passar um pouco do teto.
- Os contadores ficam na memória: reiniciar o serviço zera.
- O identificador do aparelho é sorteado e pode ser trocado por quem quiser abusar. Por isso há também o limite por IP e o teto de gasto.

## Limites conhecidos

- Ausência de alerta **não** é garantia de segurança, e o app diz isso na tela.
- Links abertos dentro do navegador interno de um app não passam pelo Sentinela.
- Outros leitores de QR só são cobertos quando abrem o link no navegador padrão.
- O Android não deixa um app apagar o cache de outros; a limpeza usa a tela do sistema.
- Testado em emulador (Android 14) e em um único celular, um realme C71 com Android 15. O leitor de QR ainda não foi testado com a câmera de verdade.
- Com a conversa online, o servidor e o Ollama leem o texto para responder. Se o domínio usa o proxy do Cloudflare, ele também tem acesso, porque o HTTPS é aberto lá. TLS protege o caminho, não esconde deles.
- A lista de sites de golpe não pôde ser conferida com o código SHA-256 publicado pelo projeto de origem, que não correspondia à versão disponível.
- Não detecta espiões avançados, como o Pegasus, e a mineração só é percebida se o código não estiver disfarçado. Use junto com o Play Protect. Mostra quanto cada app enviou fora da tela, mas não o conteúdo nem o destino.
- Para achar apps escondidos, usa `QUERY_ALL_PACKAGES`, que exige justificativa na Play Store.
- Bateria, memória e velocidade da rede neural ainda não foram medidas em um aparelho.
- O APK só traz bibliotecas para celulares ARM.

## Rodar pelo código

Requer JDK 21 e o Android SDK 36.

```
git clone https://github.com/FlavysonFelipe314/sentinela
cd sentinela
./gradlew :core:test :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

Sem mais nada, o app sai sem a conversa online. Para incluí-la, publique `servidor/` e informe o endereço, que precisa ser https:

```
./gradlew :app:assembleDebug -Pservidor=https://seu-endereco
```

Servidor (a chave do Ollama fica só nele, nunca no APK):

```
docker build -f servidor/Dockerfile -t sentinela-servidor .
docker run -p 8787:8787 -e OLLAMA_API_KEY sentinela-servidor
cd servidor && python -m unittest
```

Sem chave, use o `docker-compose.yml`, que sobe o Ollama ao lado. Autentique uma vez com `docker compose exec ollama ollama signin`.

O modelo padrão é o gemma4; troque com a variável `MODELO`. As outras estão em [limites de uso](#limites-de-uso-do-servidor).

A rede neural (59 MB) fica em `app/src/main/assets/neural/`. Para gerá-la, baixe `onnx/model_int8.onnx` e `tokenizer.json` de [Xenova/multilingual-e5-small](https://huggingface.co/Xenova/multilingual-e5-small), salve como `e5-small-int8.onnx` e `e5-tokenizer.json` em `ml/models/` e rode `python ml/run.py prune`.

Para treinar de novo, extraia as bases em `ml/data/phiusiil`, `ml/data/uci_sms` e `ml/data/tranco`:

```
pip install -r ml/requirements.txt
python ml/run.py url messages prune neural search
```

## Próximos passos

1. Reunir golpes reais em português, com consentimento e anonimizados, para uma avaliação confiável.
2. Testar em mais aparelhos e medir bateria e latência.
3. Avaliar a conversa com pessoas de fora.
4. Troca de chaves pós-quântica entre o app e o servidor.

## Como contribuir

Abra uma [issue](https://github.com/FlavysonFelipe314/sentinela/issues) contando o problema ou a ideia, ou mande um pull request com os testes passando. Alarmes falsos e golpes que passaram ajudam muito: apague nomes, telefones e outros dados pessoais antes de enviar.

**Não envie APKs maliciosos.** O nome do pacote e o SHA-256 bastam. Falhas de segurança têm um caminho próprio, em [SECURITY.md](SECURITY.md).

## Créditos

Código sob a [licença MIT](LICENSE). Modelos e listas de terceiros seguem as licenças deles, reunidas em [LICENCAS-DE-TERCEIROS.md](LICENCAS-DE-TERCEIROS.md): LAMDA, Echap, Phishing.Database, malware-filter, multilingual-e5, PhiUSIIL, SMS Spam Collection e Tranco. A página usa as fontes Bricolage Grotesque e Instrument Sans (SIL OFL).

Feito por [Flavyson Felipe](https://www.linkedin.com/in/flavysonfelipe/), com apoio do Claude Code.
