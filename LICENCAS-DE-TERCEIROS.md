# Licenças de terceiros

A licença MIT deste repositório cobre o código do Sentinela. O material abaixo é de outras pessoas e continua com a licença original.

## Vai dentro do app

| Arquivo | Origem | Licença | O que foi mudado |
|---|---|---|---|
| `app/src/main/assets/neural/` | [multilingual-e5-small](https://huggingface.co/intfloat/multilingual-e5-small), na versão ONNX de [Xenova](https://huggingface.co/Xenova/multilingual-e5-small) | MIT | Vocabulário reduzido para português e inglês |
| `spies.txt` | [Echap, stalkerware-indicators](https://github.com/AssoEchap/stalkerware-indicators) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Só nome, tipo, pacotes e certificados, em outro formato |
| `phishing.bin` | [Phishing.Database](https://github.com/Phishing-Database/Phishing.Database) | MIT | Domínios convertidos em hashes |
| `app_model.bin`, `app_hashes.bin` | [LAMDA, IQSeC Lab](https://huggingface.co/datasets/IQSeC-Lab/LAMDA) | MIT | Modelo treinado e hashes extraídos da base |
| `url_model.bin` | [PhiUSIIL](https://archive.ics.uci.edu/dataset/967/phiusiil+phishing+url+dataset) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Modelo treinado com a base |
| `url_model.bin`, `reputation.bin` | [Tranco](https://tranco-list.eu) | A lista reúne fontes com licenças próprias, entre elas CC BY 3.0 e CC BY-SA 4.0 | Modelo treinado e domínios convertidos em hashes |
| `message_model.bin`, `neural_head.bin` | [SMS Spam Collection](https://archive.ics.uci.edu/dataset/228/sms+spam+collection) | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) | Modelos treinados com uma amostra |

Os arquivos sem pasta ficam em `core/src/main/resources/sentinela/`.

## Baixado pelo celular, só se a pessoa ligar

A Proteção online baixa a lista [phishing-filter, do malware-filter](https://gitlab.com/malware-filter/phishing-filter), [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/). Ela não faz parte deste repositório.

## Bibliotecas

AndroidX, Jetpack Compose, CameraX, ZXing e Kotlin usam a Apache 2.0. O ONNX Runtime e o FastAPI usam a MIT. O httpx e o Starlette usam a BSD de 3 cláusulas. Elas são baixadas na compilação.

## Texto da licença MIT

Phishing.Database: Copyright (c) 2018-2026 Mitchell Krog, Nissar Chababy e Phishing.Database Contributors.
LAMDA: IQSeC Lab. multilingual-e5-small: Liang Wang e coautores (intfloat).

> Permission is hereby granted, free of charge, to any person obtaining a copy
> of this software and associated documentation files (the "Software"), to deal
> in the Software without restriction, including without limitation the rights
> to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
> copies of the Software, and to permit persons to whom the Software is
> furnished to do so, subject to the following conditions:
>
> The above copyright notice and this permission notice shall be included in all
> copies or substantial portions of the Software.
>
> THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
> IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
> FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
> AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
> LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
> OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
> SOFTWARE.
