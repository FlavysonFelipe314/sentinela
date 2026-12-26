"""Corpus sintetico em portugues, gerado por modelos de frase.

Nao ha base publica grande de golpes em pt-BR com licenca clara. Os textos abaixo imitam padroes
divulgados por bancos e pela imprensa. A avaliacao usa outro conjunto, escrito a mao (holdout_pt.json).
"""
SLOT = {
    "banco": ["Itaú", "Bradesco", "Santander", "Nubank", "Caixa", "Banco do Brasil", "Inter", "PicPay", "Mercado Pago", "seu banco"],
    "loja": ["Magalu", "Amazon", "Shopee", "Mercado Livre", "Americanas", "Casas Bahia", "farmácia", "padaria do bairro"],
    "org": ["Receita Federal", "Detran", "INSS", "Correios", "Serasa", "Polícia Federal", "Justiça"],
    "nome": ["Ana", "Carlos", "Bia", "João", "Marcos", "Juliana", "dona Lúcia", "Pedro"],
    "fam": ["mãe", "pai", "vó", "tia", "filho", "amor", "irmão"],
    "valor": ["R$ 1.250,00", "R$ 89,90", "R$ 3.499,00", "R$ 47,30", "R$ 850", "R$ 2.780,00", "R$ 15,00"],
    "link": ["http://bit.ly/3xYz", "https://regulariza-ja.com/cpf", "www.atualiza-app.online", "https://painel-cliente.site/a"],
    "bom": ["https://www.gov.br", "https://www.correios.com.br", "https://maps.google.com", "https://www.youtube.com/watch"],
    "hora": ["10h", "14:30", "amanhã cedo", "19h", "hoje à tarde", "sábado"],
    "prazo": ["hoje", "em 24 horas", "imediatamente", "até as 18h", "nos próximos 30 minutos"],
    "fone": ["0800 591 2233", "11 98888-7766", "4004-1234", "(21) 97777-1212"],
}
SCAM = """
{banco}: compra aprovada de {valor}. Se não reconhece, ligue agora para {fone}
{banco} informa: sua conta será bloqueada {prazo}. Atualize seus dados em {link}
Detectamos acesso suspeito no seu {banco}. Confirme sua senha e o código recebido {prazo}: {link}
Prezado cliente, seus pontos {banco} expiram {prazo}. Resgate agora: {link}
Sou da central de segurança do {banco}. Preciso que faça um pix de teste para cancelar a transação de {valor}
Aqui é do {banco}, instale o aplicativo de suporte AnyDesk para removermos o vírus do seu celular
Para estornar o valor de {valor} me informe o código que chegou por SMS
{org}: consta pendência no seu CPF. Regularize {prazo} para evitar bloqueio: {link}
{org}: sua encomenda foi taxada. Pague {valor} {prazo} ou ela será devolvida {link}
{org}: sua CNH será suspensa por multa em aberto. Consulte e pague com desconto {link}
Intimação da {org}: há um processo em seu nome. Evite a prisão regularizando {prazo} {link}
{org}: você tem valores a receber de {valor}. Informe o CPF e pague a taxa de liberação {link}
Oi {fam}, meu celular quebrou, esse é meu número novo. Salva aí e apaga o antigo
Oi {fam}, troquei de número. Preciso pagar uma conta {prazo} e meu app do banco não funciona, consegue fazer um pix de {valor}? Te devolvo amanhã
{fam}, estou numa emergência, não conta pra ninguém. Manda {valor} no pix da minha amiga {nome}
Parabéns! Você foi sorteado pela {loja} e ganhou um prêmio de {valor}. Resgate {prazo} em {link}
{loja}: seu número foi selecionado para receber um celular grátis. Pague só o frete {link}
Vaga home office {loja}: ganhe {valor} por dia curtindo vídeos. Chame no WhatsApp {fone}
Trabalhe meio período avaliando produtos da {loja}, renda de {valor} por dia sem experiência {link}
Invista {valor} e receba o triplo em 1 hora, lucro garantido. Grupo exclusivo {link}
Robô de investimento com retorno garantido de 10% ao dia. Deposite {valor} por pix {prazo}
Empréstimo aprovado sem consulta ao Serasa! Deposite {valor} de taxa para liberar o crédito
Seu WhatsApp será desativado {prazo}. Envie o código de 6 dígitos para confirmar
Oi, aqui é o suporte da {loja}, enviei um código para confirmar seu anúncio, me passa por favor
Tenho fotos suas íntimas. Pague {valor} em bitcoin {prazo} ou envio para seus contatos
Sou advogado do seu processo, o valor foi liberado. Para receber, faça um pix das custas de {valor} {prazo}
Boleto em atraso, último aviso antes do protesto. Segunda via com desconto: {link}
Seu pagamento da Netflix falhou. Atualize o cartão {prazo} para não perder o acesso {link}
Baixe o novo módulo de segurança {banco} pelo link e habilite a acessibilidade {link}
""".strip().splitlines()
HAM = """
{banco}: compra aprovada no cartão final 1234, {valor}, {loja}
{banco}: você recebeu um pix de {valor} de {nome}
{banco}: sua fatura fechou em {valor}. Vencimento dia 10. Consulte no app
Seu código de verificação é 482913. Não compartilhe com ninguém
{banco}: nunca pedimos senha ou código por telefone. Em caso de dúvida, use o app
{loja}: seu pedido saiu para entrega e chega {hora}
{loja}: pedido 88213 confirmado. Acompanhe pelo aplicativo
{org}: objeto postado, acompanhe no site oficial {bom}
{org}: seu agendamento está confirmado para {hora}
Oi {fam}, cheguei bem. Te ligo {hora}
{fam}, passa no mercado e traz pão e leite por favor
Oi {nome}, tudo bem? Vamos almoçar {hora}?
{nome}, te mandei o pix do churrasco, {valor}, confere aí
Pode me passar sua chave pix? Quero pagar a minha parte da pizza
Reunião confirmada para {hora}, o link está no convite do calendário
Lembrete: consulta com a dra. {nome} {hora}. Responda 1 para confirmar
Bom dia grupo! {nome} faz aniversário hoje, parabéns
Olha esse vídeo que engraçado {bom}
O condomínio informa: manutenção do elevador {hora}
Sua corrida chegou. Procure o carro prata, motorista {nome}
{nome}, o aluguel desse mês ficou {valor}, pode transferir até sexta
Promoção {loja}: 20% de desconto em toda a loja neste fim de semana
Você consegue me ligar agora? Estou na porta
Professor avisou que a prova foi remarcada para {hora}
Estou no trânsito, chego em 20 minutos
Segue o endereço da festa: rua das Flores 120, {hora}
{fam}, esqueci a carteira em casa, você pode trazer?
O boleto da escola vence dia 5, já paguei {valor}
Troquei o óleo do carro hoje, ficou {valor}
Conseguiu a vaga? Me conta como foi a entrevista na {loja}
Sua internet passará por manutenção programada {hora}
Obrigado pela compra, {nome}! Avalie seu atendimento quando puder
""".strip().splitlines()


def generate(rng, per_template=60):
    out = []
    for label, templates in ((1, SCAM), (0, HAM)):
        for k, t in enumerate(templates):
            seen = set()
            for _ in range(per_template):
                seen.add(t.format(**{s: v[rng.integers(len(v))] for s, v in SLOT.items()}))
            out += [(x, label, f"{label}-{k}") for x in sorted(seen)]
    return out
