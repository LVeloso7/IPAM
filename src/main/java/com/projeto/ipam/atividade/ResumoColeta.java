package com.projeto.ipam.atividade;

public record ResumoColeta(long id, String situacao, int consultas,
        int ipsRecebidos, int ipsRegistrados, String erro) {
}