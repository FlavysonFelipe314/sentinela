# Modelos: dados, avaliação e limites

## Links

- **Entrada:** apenas o domínio, sem `www`. n-gramas de 3 a 5 bytes, FNV-1a, 131.072 posições.
- **Dados:** PhiUSIIL e uma amostra da lista Tranco. Máximo de 100 exemplos por domínio registrável.
- **Partição:** 70/10/20 por domínio registrável. A regularização e os limiares saem da validação; o teste só gera o relatório.
- **Aumento de dados:** 35% dos legítimos recebem um subdomínio comum (`app.`, `login.`...), porque as bases quase não têm legítimos com subdomínio.
- **Papel no motor:** sozinho gera no máximo "Desconfie", nunca "Provável golpe".

Resultado completo em `ml/reports/url.json`.

Limites conhecidos:
- As taxas também foram medidas sobre legítimos com o mesmo aumento artificial. Com links reais do dia a dia podem ser outras.
- O modelo foi avaliado isolado. O ganho do motor completo (marca imitada, encurtador, homóglifo) tem testes de comportamento, mas não uma medição em escala.
- A Tranco mede popularidade, não honestidade, e pode conter sites maliciosos.

## Mensagens

- **Rede neural:** embedding do multilingual-e5-small (licença MIT, int8) e um classificador linear.
- **Dados:** cerca de 150 frases em português escritas à mão, corpus sintético por modelos de frase e uma amostra da SMS Spam Collection.
- **Papel no motor:** com alta confiança, levanta no máximo "Desconfie" sozinha. "Provável golpe" exige também uma tática reconhecida.
- **Reserva:** se a rede não rodar, entra o modelo linear antigo (ROC-AUC 0,645 nas 40 frases do holdout), que só reforça as regras. A rede fez 0,965 nas mesmas frases.

| Conjunto | Uso | Golpes | Falsos alarmes |
|---|---|---|---|
| `holdout_pt.json` | desenvolvimento; orientou regras e exemplos de treino | 20/20 | 0/20 |
| `dev_pt.json` | desenvolvimento | 10/10 | 0/10 |
| `blind_pt.json` | já medido antes com as regras (3/12); não orientou mudanças | 10/12 | 1/12 |
| `blind2_pt.json` | escrito antes do treino da rede, medido uma única vez | 12/12 | 0/12 |

Todos são pequenos e do mesmo autor. Com 12 golpes, acertar 12 ainda é compatível com um acerto real bem menor (cerca de 78%, no limite inferior de 95%). **Ao ajustar algo olhando um conjunto cego, ele vira desenvolvimento e é preciso criar outro.**

## Assistente

Classificador de assunto sobre o mesmo embedding, treinado com `ml/src/intents_pt.txt`, somado à busca BM25. Se a classe "fora" vencer, ele diz que não sabe. No conjunto `questions_pt.json`, escrito antes do treino, recusou 10 de 10 perguntas fora do assunto e mostrou o guia certo em 25 de 30. A primeira medição, com menos guias, deu 9 de 10 e 27 de 30. A regra de recusa foi ajustada depois olhando a margem também nesse conjunto, então ele não é mais cego.

O conteúdo dos guias foi escrito para este projeto e **não passou por revisão jurídica nem de um banco**. Prazos e canais podem mudar.

## Conversa (LLM)

`python bench/nuvem.py saida.md gemma4:cloud` roda 19 conversas (29 falas) com as instruções e ferramentas do app e resultados simulados.

| Modelo na nuvem, primeira rodada | Ferramenta certa | Mediana por resposta | Custo das 29 respostas |
|---|---|---|---|
| **gemma4** (escolhido) | 14 de 17 | 2,7 s | US$ 0,0076 |
| glm-5.3-flash | 15 de 17 | 3,6 s | US$ 0,0125 |
| gpt-oss:120b | 12 de 17 | 3,0 s | US$ 0,0087 |

A escolha foi por leitura das conversas do gemma4 e do gpt-oss; as do glm não foram lidas. O gpt-oss sugeriu a um adolescente chantageado guardar as fotos na nuvem. Depois de ajustar as instruções e anexar o guia à fala, o gemma4 acertou 13 de 13. **Esse número é otimista:** as instruções foram ajustadas nas mesmas conversas, e quatro casos deixaram de exigir ferramenta porque o app já anexa o guia ou a análise.

### Modelos no aparelho (versões 0.3 a 0.7, retirados)

Os testes rodavam as mesmas 7 conversas em qualquer modelo LiteRT-LM, com o prompt e o filtro do app. A avaliação foi por leitura, por quem fez o sistema, com o guia certo já indicado. Falha que continua no Gemma 4 E2B: sugere o Disque 100 sem saber a idade da pessoa.

| Medição no computador, 4 threads | Primeira palavra | Escrita |
|---|---|---|
| Gemma 4 E2B | 4,5 s | 18 tokens/s |
| Gemma 4 E2B, instruções lidas na abertura | 1,5 s | 21/s |
| Gemma 4 E2B, com decodificação especulativa | 1,5 s | 12/s (pior, descartada) |

**Ferramentas:** em 9 perguntas, o Gemma escolheu certo em 6, depois de um ajuste na instrução. As três que ele errou passaram a ser reconhecidas pelo código, que responde na hora.

**Modelo pequeno:** o Qwen3.5-0.8B sem ajuste foi reprovado. Repetiu frases, deu conselho confuso ("descansar e descansar") e em um teste escreveu sem parar por 60 s. O LFM2.5-1.2B foi vago e tranquilizou quem ainda falava com o golpista. O Qwen3-0.6B escreveu "ajude o golpista com a devolução do Pix".

## Código dos apps

**Dados:** LAMDA, 1.008.381 apps de 2013 a 2025 (sem 2015), 369.906 maliciosos segundo pelo menos 4 antivírus. São tabelas de características; nenhum vírus foi baixado. O alarme falso também foi medido em 30 apps atuais do F-Droid.

**Modelo:** linear, com 4.300 sinais do manifesto e dos endereços no código. Árvores com 350 sinais deram o mesmo resultado e pesavam mais. As listas de API da base ficaram de fora porque a extração dela difere da que é possível no aparelho.

**Como foi medido:** treina até um ano e testa nos seguintes, porque vírus novo é sempre do futuro. Corte de 1% de alarme falso no último ano do treino:

| Treino até | Testado em | Vírus | Detectados | Escondidos em app legítimo | Alarme falso |
|---|---|---|---|---|---|
| 2020 | 2021 | 35.627 | 84% | 50% | 0,8% |
| 2021 | 2022 | 41.648 | 82% | 38% | 0,8% |
| 2022 | 2023 | 7.892 | 71% | 27% | 0,5% |
| 2022 | 2024 | 794 | 54% | 17% | 0,4% |

A IA perde força a cada ano, então precisa ser treinada de novo. "Escondidos em app legítimo" soma ao vírus os sinais de um app honesto do mesmo ano.

**Modelo do app:** treinado com a parte de treino de todos os anos. Nos apps reservados de 2022 a 2025, detecta 89% com 0,5% de alarme falso e 53% com 0,1%. É mais otimista que a tabela, porque ele já viu apps dos mesmos anos. Os cortes foram escolhidos nesses mesmos apps. Dos 30 do F-Droid, nenhum foi acusado.

**Versão anterior:** usava a Drebin-215, de 2010 a 2012. Pegava 95% dos vírus da base, mas 1% quando eles traziam bibliotecas e permissões atuais. A média escondia que o modelo aprendeu a idade do app, não o perigo.

**Decisão final:** a IA é uma das provas, junto com arquivo conhecido, código de mineração, app escondido e envio de dados. Permissões sozinhas nunca bastam para dizer "perigoso". Tratando os 30 apps do F-Droid como instalados fora da loja, 25 ficaram sem aviso, 5 pediram atenção e nenhum foi chamado de perigoso. Essa regra foi ajustada olhando esses mesmos 30 apps, então o resultado é otimista.

**Limites:** a base tem poucos vírus recentes (794 em 2024 e 23 em 2025) e nada de 2026. Nenhum vírus real foi executado. Os 8 apps de `testes/simulados` provam que as regras funcionam, não a taxa de detecção: foram escritos por quem escreveu as regras. Código ofuscado ou baixado depois da instalação pode escapar.

## Lista de reputação

Os 20 mil domínios mais populares, menos plataformas de hospedagem, guardados como SHA-256 truncado em 64 bits. Um hash fraco permitiria registrar um domínio que colidisse de propósito com um popular.
