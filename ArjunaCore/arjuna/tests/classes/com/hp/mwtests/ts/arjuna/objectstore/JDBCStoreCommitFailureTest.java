/*
   Copyright The Narayana Authors
   SPDX-License-Identifier: Apache-2.0
 */

package com.hp.mwtests.ts.arjuna.objectstore;

import static org.junit.Assert.assertFalse;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;

import javax.sql.DataSource;

import org.h2.jdbcx.JdbcDataSource;
import org.junit.Test;

import com.arjuna.ats.arjuna.common.ObjectStoreEnvironmentBean;
import com.arjuna.ats.arjuna.common.Uid;
import com.arjuna.ats.arjuna.state.OutputObjectState;
import com.arjuna.ats.internal.arjuna.objectstore.jdbc.JDBCStore;

/**
 * A state that is written and then fails to commit is not in the store, so
 * write_committed must not report it as stored.
 */
public class JDBCStoreCommitFailureTest {

    private static volatile boolean failCommit;

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, Object target) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{ type }, (self, method, args) -> {
            if (failCommit && "commit".equals(method.getName())) {
                throw new SQLException("connection lost during commit", "08006");
            }
            try {
                Object result = method.invoke(target, args);
                if (result instanceof Connection) {
                    return proxy(Connection.class, result);
                }
                return result;
            } catch (InvocationTargetException e) {
                throw e.getCause();
            }
        });
    }

    @Test
    public void writeCommittedReportsFailureWhenTheCommitFails() throws Exception {
        JdbcDataSource h2 = new JdbcDataSource();
        h2.setURL("jdbc:h2:mem:commitfailure" + System.nanoTime() + ";DB_CLOSE_DELAY=-1");

        DataSource dataSource = proxy(DataSource.class, h2);

        ObjectStoreEnvironmentBean bean = new ObjectStoreEnvironmentBean();
        bean.setJdbcDataSource(dataSource);

        JDBCStore store = new JDBCStore(bean);

        OutputObjectState state = new OutputObjectState();
        state.packString("a state that will not be committed");

        failCommit = true;
        try {
            assertFalse("write_committed reported success although the commit failed",
                    store.write_committed(new Uid(), "typeName", state));
        } finally {
            failCommit = false;
        }
    }
}
