# Tarefas

Uma por vez, na ordem. Marque `[x]` só depois da verificação.

## Colocar para funcionar
- [x] **1. Testes do worker.** Verificação: `npm test` com tudo passando.
- [x] **2. Compilar o app** e corrigir erros com a menor mudança possível. Verificação: APK gerado (local ou no Actions).
- [x] **3. Publicar o worker** (README, passos 1 e 2). Verificação: o `curl` em `/api/feed` devolve commits reais.
- [ ] **4. Conectar o app.** Verificação: mural carrega, filtro por repositório funciona, tocar num commit gera o resumo, cadastrar e remover um site funciona.
- [x] **5. Webhook da org** (README, passo 3). Verificação: um push de teste aparece no topo do mural já resumido.
- [ ] **6. Avisos** (README, passo 5). Verificação: notificação chega com o app fechado e com o app aberto.

## Depois, só se quisermos
- [ ] Assinatura fixa do APK (keystore guardada em secret do GitHub Actions), para atualizar sem desinstalar.
- [ ] Tocar no aviso levar direto ao card do commit.
- [ ] Bolinha de "no ar / fora do ar" em cada site.
- [ ] Mostrar o último mural salvo quando estiver sem internet.
