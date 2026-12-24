package net.mrowser.web

import org.json.JSONObject

/**
 * Pure: the page scripts behind the password manager.
 *
 * Capture listens for a login form being submitted (and for a submit button being
 * pressed, which SPA logins often do without a submit event) and hands the pair to the
 * native bridge, which decides whether to ask. Autofill fills a form only when its
 * fields are still empty, so a page's own prefill is never overwritten.
 */
object CredentialScripts {

    const val BRIDGE = "MrowserLogin"

    fun capture(): String = "(function(){" +
        "if(window.__mrowserLoginCapture)return;window.__mrowserLoginCapture=1;" +
        "function read(f){" +
        "var p=f.querySelector('input[type=\"password\"]');if(!p||!p.value)return null;" +
        "var u=f.querySelector('input[autocomplete=\"username\"],input[autocomplete=\"email\"]," +
        "input[type=\"email\"],input[type=\"tel\"],input[type=\"text\"]');" +
        "return {u:u?u.value:'',p:p.value};}" +
        "function send(f){try{var v=read(f);if(v&&window.${BRIDGE})window.${BRIDGE}.save(" +
        "location.hostname,v.u,v.p);}catch(e){}}" +
        "document.addEventListener('submit',function(ev){var f=ev.target;" +
        "if(f&&f.tagName==='FORM')send(f);},true);" +
        "document.addEventListener('click',function(ev){var b=ev.target;" +
        "while(b&&b!==document.body&&b.tagName!=='BUTTON'&&b.tagName!=='INPUT')b=b.parentElement;" +
        "if(!b||b===document.body)return;" +
        "var f=b.form||(b.closest?b.closest('form'):null);if(!f)return;" +
        "setTimeout(function(){send(f);},80);},true);" +
        "})()"

    fun autofill(username: String, password: String): String {
        val u = JSONObject.quote(username)
        val p = JSONObject.quote(password)
        return "(function(u,p){var tries=0;function go(){try{" +
            "var pw=document.querySelector('input[type=\"password\"]:not([disabled])');" +
            "if(!pw)return false;" +
            "var scope=pw.form||(pw.closest?pw.closest('form'):null)||document;" +
            "var user=scope.querySelector('input[autocomplete=\"username\"],input[autocomplete=\"email\"]," +
            "input[type=\"email\"],input[type=\"tel\"],input[type=\"text\"]');" +
            "function set(el,v){if(!el||el.value)return;" +
            "var proto=el.tagName==='TEXTAREA'?HTMLTextAreaElement.prototype:HTMLInputElement.prototype;" +
            "var d=Object.getOwnPropertyDescriptor(proto,'value');" +
            "if(d&&d.set){d.set.call(el,v);}else{el.value=v;}" +
            "el.dispatchEvent(new Event('input',{bubbles:true}));" +
            "el.dispatchEvent(new Event('change',{bubbles:true}));}" +
            "if(u)set(user,u);set(pw,p);return true;" +
            "}catch(e){}" +
            "if(++tries<6)setTimeout(go,600);return false;}go();})($u,$p)"
    }
}
