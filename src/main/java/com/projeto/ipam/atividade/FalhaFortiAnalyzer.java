package com.projeto.ipam.atividade;

public class FalhaFortiAnalyzer extends RuntimeException {

    public FalhaFortiAnalyzer(String mensagem) {
        super(mensagem);
    }

    public FalhaFortiAnalyzer(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}