package com.multify.intraday;

import android.content.Context;
import androidx.core.app.NotificationManagerCompat;
import java.util.Set;

/** Scope the check to Multify notification listeners in this Android profile.
 * Never log another application's name or touch its orders. */
final class InstallGuard {
    static final String MESSAGE="Older Multify alert access enabled · check its trades before turning off its notification access";
    static boolean clear(String self,Set<String> packages){
        for(String pkg:packages)if(!self.equals(pkg)&&pkg.startsWith("com.multify.intraday."))return false;
        return true;
    }
    static boolean single(Context context){
        try{return clear(context.getPackageName(),NotificationManagerCompat.getEnabledListenerPackages(context));}
        catch(RuntimeException e){return false;}
    }
    static boolean otherAppOrder(String reference,java.util.function.Predicate<String> owns){
        return reference.matches("M[0-9a-f]{16}[EASXG]")&&!owns.test(reference.substring(0,17));
    }
}
