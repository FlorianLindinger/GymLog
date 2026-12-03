

add timer to app. turn on screen and once vibrate. per exercsie auto. can it talk to watch?

Add way to delete entry
_____________


Syncing directly from your Withings scale
You can't sensibly connect to the scale itself. Its Bluetooth protocol isn't published, and Wi-Fi models upload straight to Withings' servers anyway. What does work is reading from Withings' own online service (their official API) and skipping both the Withings app → Health Connect step and the Health Connect sync:
GymLog would get a "Connect Withings" login once. After that it fetches weight, fat % and muscle mass straight from Withings, typically within a minute of you stepping on the scale.
You need a free developer account at developer.withings.com. The app key sits inside the APK, which is fine for personal use but not for publishing the app.
It's roughly a day of work: the login screen, token refresh, and fetching and merging the measurements. I can build it if you want.
A quick fix to try first: in the Withings app, check that Health Connect syncing is on and that Android isn't battery-restricting the Withings app. Most of the delay usually comes from that background sync.


make larger plot nice in body when i click on them. maybe all data lines?

fix stats tab

Think what exercise might want to do less like the shoulder ones 

Check also that not stuff too yellow or orange or red . Maybe ask AI for weighing curve of fatigue 

More seat height numbers? but only if helps 

Dip Klimmzug 8,10,
28

Ask ai what warnings for no increase and trend make sense and what windows. 

Green should never feel bad

Custom watch timer app?

Actually consider all machines 

Find wrist curl setup 

Ask AI what is not good for muscle growth . And I guess what I should add

Kabelzug für Unterarme wrist curl both ways

Gibt es noch mehr exercises wo ich Unterarm mit wrists einfügen kann

Maybe I still want colors in within exercise history

Alle Maschinen in gym überlegen 

Add Klimmzüge ding 

Safe more power

Clean up texts regarding 1RM

I could do trend numbers inline in gym
Make y larger in plot of specific exercise 
Kind of no reason for any of trends until many entries with up and down.

When does it start to scroll menu on many entries

Should in exercise also be percent increase of 1rm? Ask ai how to long term account for slowdown. Same arg for weight increase I guess but that's why we have per exercise limits.

What does color code for 1rm mean in exercise history. Maybe think of something better. Maybe just red to green with 3 month windows for that 

Somehow make that green categorization is never fatigued. Maybe increase weight in specific or increase long term weight or short term.

Have 1rm warning also over time since doing less exercise shouldn't be excuse?

Do I explain somewhere what all contributes to order. Eg what is time frame where amount of trainings is considered and trends and so on. I guess should also be a setting with durations and weights of setting. Maybe also amount of trainings instead of days

How to sync faster


Ask AI for reasonable warning limits for rm1 and weights
waht is the x numbers no increase actually doing?. i guess it should be rather slope if i go up and dwon over that time. but percentage is bad i guess.. maybe it should just not count a decrease and then increase as no increase? hm maybe it should tho
What should we set for window for increase and trend warnings. Should it generally write somewhere the trend line. I guess 2 months for both sound fine. Should I also do a volume trend over longer time? If flat it could be a volume down after an increase. Should I do a warning for amount when staying a long enough time at same? Maybe 1 or 2 month .
Over what timescale is volume trend and what does it mean to need +5 %. Maybe don't print the 5% but just appear when below that
think about porogess warning settings per exercise.
think about more warning options (ask AI aswell) and implenet. look how the warning appear and make easy to disable from warning or to disapble once....
Ask AI how often should Increase weight 
Warning if reps decrease percentage stronger than should -> tips from AI. 
Warning for? Decrease from first and from previous. -> more time or less set

Plot for moving window. Total hours exercises. Total number of trainings. Is moving better than plot of individual. Or is per week averaging already fine. Number stats are already per interval selected but would sill be nice to see how those stats moved over time . Movin average 2 week total gym hourse plot.
fix stats
Overall avergae Upgrades per gym day and per month and per device a plot
add a stats button next to menu and add: There should be for exmaple state like gym/week over some specific period and also graphs for that. Also gym duration counting from the first to last set added in a day and stats and plots

Maybe a way to only add one set at a time. Maybe add one and where the current wheel that would be added is highlighted. Or single wheel option

Can I sync faster from scale

Weg finden vor Gym mehr zu essen über Tag verteilt . Ask ai

==================
# test and manual todo
==================

test: indicate if new low or high in body in all or in x days hisroty

Add at least other conceivable gym things to list so they appear green. Like all all. Even leg stuff 

==================
in end:
==================

redo screenshots and readme and fix for release

ask AI for more ideas

ask for cleanup and removeal of backwards compatriblity

Let new AI go over all

remove migration code and backwards comaptaglitay by assuming all files are uptodtate. ask AI if file is updote if opended in prevous version
eventually ask for remove file backwards comaptilöbity  code and clean file of outdates stuff or update files 

Ask it to simplify in end even if it means to change the file skeme