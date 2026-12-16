package cn.tcm.platform.qa;

import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class IndexArtifactPolicyTest {
    @Test void lateAttemptWrongConfigurationAndIncompleteArtifactsNeverCommit() throws Exception {
        Class<?> policy;
        try {policy=Class.forName("cn.tcm.platform.qa.domain.IndexArtifactPolicy");}
        catch(ClassNotFoundException e){fail("Artifact fences are not implemented");return;}
        var commit=policy.getMethod("canCommit",String.class,String.class,boolean.class,String.class,String.class,int.class,int.class,String.class,String.class);
        assertThat(commit.invoke(null,"run1","run1",true,"cfg","cfg",2,2,"digest","digest")).isEqualTo(true);
        assertThat(commit.invoke(null,"old","new",true,"cfg","cfg",2,2,"digest","digest")).isEqualTo(false);
        assertThat(commit.invoke(null,"run","run",false,"cfg","cfg",2,2,"digest","digest")).isEqualTo(false);
        assertThat(commit.invoke(null,"run","run",true,"old","new",2,2,"digest","digest")).isEqualTo(false);
        assertThat(commit.invoke(null,"run","run",true,"cfg","cfg",2,1,"digest","digest")).isEqualTo(false);
        assertThat(commit.invoke(null,"run","run",true,"cfg","cfg",2,2,"old","new")).isEqualTo(false);
        var read=policy.getMethod("canRead",String.class,String.class,long.class,long.class);
        assertThat(read.invoke(null,"READY","ACTIVE",1L,1L)).isEqualTo(true);
        assertThat(read.invoke(null,"STAGING","ACTIVE",1L,1L)).isEqualTo(false);
        assertThat(read.invoke(null,"READY","ACTIVE",1L,2L)).isEqualTo(false);
        assertThat(policy.getMethod("canActivate",boolean.class,boolean.class,boolean.class).invoke(null,true,false,true)).isEqualTo(false);
    }
}
