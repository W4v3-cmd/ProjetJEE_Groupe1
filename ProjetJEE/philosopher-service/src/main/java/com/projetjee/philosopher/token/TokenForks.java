package com.projetjee.philosopher.token;

import com.projetjee.philosopher.Forks;

// Partie 3.3 : les fourchettes s'obtiennent en récupérant leurs jetons auprès des autres philosophes.
public class TokenForks implements Forks {

    private final TokenNode node;
    private final int left;
    private final int right;

    public TokenForks(TokenNode node, int left, int right) {
        this.node = node;
        this.left = left;
        this.right = right;
    }

    @Override
    public void take() throws InterruptedException {
        node.acquire(left, right);
    }

    @Override
    public void putDown() {
        node.release();
    }
}
