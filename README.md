# Sentinela

App Android que verifica links, QR codes e mensagens **antes** que virem golpe. A análise roda inteira no aparelho. A internet é opcional e vem desligada. Ela tem duas chaves separadas: baixar listas de golpe, que não envia nada da pessoa, e conversar com a IA, que envia a conversa depois de um aceite.

<p>
<img src="docs/screenshots/inicio.png" width="240" alt="Tela inicial">
<img src="docs/screenshots/apps.png" width="240" alt="Verificação de apps com apps simulados">
<img src="docs/screenshots/alerta-link.png" width="240" alt="Link de golpe segurado">
<img src="docs/screenshots/assistente.png" width="240" alt="Assistente respondendo sobre Pix">
</p>

## O que faz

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

## Arquitetura

```
ml/    Python: treino, avaliação e exportação dos modelos
core/  Kotlin puro: motor de detecção, busca, relatórios e assistente
app/   Android: Compose, CameraX, ONNX Runtime, NotificationListenerService
testes/ Apps simulados e inofensivos, um para cada tipo de ameaça
servidor/ Ponte em Python entre o app e o LLM na nuvem
bench/ Avaliação do LLM e análise de APKs no computador (não vai para o app)
```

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

## Resultados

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

## Limites

- Ausência de alerta **não** é garantia de segurança, e o app diz isso na tela.
- Links abertos dentro do navegador interno de um app não passam pelo Sentinela.
- Outros leitores de QR só são cobertos quando abrem o link no navegador padrão.
- O Android não deixa um app apagar o cache de outros; a limpeza usa a tela do sistema.
- A versão 0.8 foi testada em emulador (Android 14) com o servidor no computador, mas não em um celular nem publicada.
- Com a conversa online, o servidor e o Ollama leem o texto para responder. Se o domínio usa o proxy do Cloudflare, ele também tem acesso, porque o HTTPS é aberto lá. TLS protege o caminho, não esconde deles.
- Os limites do servidor ficam na memória: reiniciar zera. O identificador do aparelho é sorteado e pode ser trocado por quem quiser abusar; por isso há também limite por IP e teto de gasto.
- A lista de sites de golpe não pôde ser conferida com o código SHA-256 publicado pelo projeto de origem, que não correspondia à versão disponível.
- Não detecta espiões avançados, como o Pegasus, e a mineração só é percebida se o código não estiver disfarçado. Use junto com o Play Protect. Mostra quanto cada app enviou fora da tela, mas não o conteúdo nem o destino.
- Para achar apps escondidos, usa `QUERY_ALL_PACKAGES`, que exige justificativa na Play Store.
- Bateria, memória e velocidade da rede neural ainda não foram medidas em um aparelho.
- O APK só traz bibliotecas para celulares ARM.

## Como rodar

Requer JDK 21 e o Android SDK 36.

```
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

Variáveis opcionais: `MODELO` (gemma4), `TETO_USD_DIA` (0.50), `PEDIDOS_DIA_APARELHO` (200), `PEDIDOS_MINUTO_IP` (30).

A rede neural (59 MB) fica em `app/src/main/assets/neural/`. Para gerá-la, baixe `onnx/model_int8.onnx` e `tokenizer.json` de [Xenova/multilingual-e5-small](https://huggingface.co/Xenova/multilingual-e5-small), salve como `e5-small-int8.onnx` e `e5-tokenizer.json` em `ml/models/` e rode `python ml/run.py prune`.

Para treinar de novo, extraia as bases em `ml/data/phiusiil`, `ml/data/uci_sms` e `ml/data/tranco`:

```
pip install -r ml/requirements.txt
python ml/run.py url messages prune neural search
```

Bases: [PhiUSIIL](https://archive.ics.uci.edu/dataset/967/phiusiil+phishing+url+dataset), [SMS Spam Collection](https://archive.ics.uci.edu/dataset/228/sms+spam+collection) e [Tranco](https://tranco-list.eu).

## Próximos passos

1. Reunir golpes reais em português, com consentimento e anonimizados, para uma avaliação confiável.
2. Testar em aparelhos físicos e medir bateria e latência.
3. Avaliar a conversa com pessoas de fora.
4. Troca de chaves pós-quântica entre o app e o servidor.

## Fontes

- Características de apps: [LAMDA, IQSeC Lab](https://huggingface.co/datasets/IQSeC-Lab/LAMDA) (ICLR 2026), MIT. Mais de 1 milhão de apps do AndroZoo, de 2013 a 2025.
- Apps espiões: [Echap, stalkerware-indicators](https://github.com/AssoEchap/stalkerware-indicators), CC-BY 4.0.
- Sites de golpe que vêm no app: [Phishing.Database](https://github.com/Phishing-Database/Phishing.Database), MIT.
- Sites recentes, pela Proteção online: [malware-filter](https://gitlab.com/malware-filter/phishing-filter), CC BY-SA 4.0.
