package io.github.kern0x1b.ideaformat.services.todo;

import com.intellij.ide.todo.TodoConfiguration;
import com.intellij.psi.search.TodoPattern;

/**
 * The IDE's TODO settings without the IDE's default pattern service. The Java comment formatter reads only
 * {@link #isMultiLine()}, which keeps its IDE default (true); the patterns play no part in formatting.
 */
public class StandaloneTodoConfiguration extends TodoConfiguration {

    @Override
    protected TodoPattern[] getDefaultPatterns() {
        return new TodoPattern[0];
    }
}
