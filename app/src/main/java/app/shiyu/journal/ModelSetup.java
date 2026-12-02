package app.shiyu.journal;

/** The timetable opens this local configuration screen and resumes when its sheet closes. */
public final class ModelSetup extends Home {
    @Override void route(){
        js("nav('settings');profile('text');sheet.addEventListener('close',()=>api('finishProfile'),{once:true})");
    }
}
