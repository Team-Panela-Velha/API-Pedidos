# Preparação dos testes unitários da N2

Conteúdo preparado a partir dos fontes consultados na branch `main` do repositório `Team-Panela-Velha/API-Pedidos`.

## Arquivos incluídos

- `src/test/java/com/pedidos/api_pedidos/service/TabServiceLifecycleTests.java`: abertura/fechamento de comanda e bloqueio por pedido não entregue (RN05/RN06), incluindo fechamento de comanda vazia (CT04).
- `src/test/java/com/pedidos/api_pedidos/domain/entity/TabEntityTests.java`: estado inicial da comanda.
- `src/test/java/com/pedidos/api_pedidos/domain/entity/OrderDomainEntityTests.java`: estado inicial do pedido e preservação dos preços/quantidades dos itens e adicionais.
- `alteracoes-pom.patch`: atualiza JaCoCo de 0.8.13 para 0.8.16.

## Aplicação

Na cópia local do repositório, crie/entre na branch de trabalho criada a partir de `main`, aplique o patch e mescle os três arquivos `.java` incluídos nas pastas correspondentes do projeto. Não apague nem substitua os testes que já existem:

```bash
git apply alteracoes-pom.patch
# Copie os três arquivos .java incluídos para os mesmos caminhos em src/test/java.
./mvnw test
./mvnw verify
```

O relatório HTML do JaCoCo é gerado em `target/site/jacoco/index.html`.

## Limitação desta preparação

O conteúdo foi preparado a partir dos arquivos lidos na `main`, mas não foi possível executá-lo com Maven nem gravar a branch no GitHub nesta sessão. A integração GitHub recusou a criação da branch com HTTP 403 (`Resource not accessible by integration`) e o ambiente local não conseguiu acessar `github.com` para clonar o projeto. Portanto, execute os comandos acima antes de considerar os testes validados.
