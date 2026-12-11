/*
 * Copyright (C) 2016-2026 phantombot.github.io/PhantomBot
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package tv.phantombot.datastore2;

import org.jooq.Transaction;
import org.jooq.TransactionContext;
import org.jooq.TransactionProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Runs the transactions of jOOQ, {@code dsl().transaction(...)}, on a Spring transaction manager
 * <p>
 * Outside a Spring transaction a jOOQ transaction starts one; inside, it is a nested transaction on a savepoint, so a failure
 * rolls back only its own part
 *
 * @author mcawful
 */
final class SpringTransactionProvider implements TransactionProvider {

    /**
     * A jOOQ transaction, holding the Spring transaction it runs in
     *
     * @param status the Spring transaction
     */
    private record SpringTransaction(TransactionStatus status) implements Transaction {
    }

    private final PlatformTransactionManager transactionManager;

    /**
     * Constructor
     *
     * @param transactionManager the transaction manager of the datastore
     */
    SpringTransactionProvider(PlatformTransactionManager transactionManager) {
        this.transactionManager = transactionManager;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void begin(TransactionContext ctx) {
        ctx.transaction(new SpringTransaction(this.transactionManager.getTransaction(
                new DefaultTransactionDefinition(TransactionDefinition.PROPAGATION_NESTED))));
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void commit(TransactionContext ctx) {
        this.transactionManager.commit(((SpringTransaction) ctx.transaction()).status());
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public void rollback(TransactionContext ctx) {
        this.transactionManager.rollback(((SpringTransaction) ctx.transaction()).status());
    }
}
